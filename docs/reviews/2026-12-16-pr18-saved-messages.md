# Review: PR 18, Saved messages and Forward of texts (post-merge)

Diff: `d1ff976^1..d1ff976` (63 files). Reviewed 2026-12-16.

## Verdict

**Needs fixes: 1, 2, 3 and 4.** No revert. Saved messages do not leave the phone by themselves, there is no schema change, and
the default is "erase" on every path. Finding 1 is the important one: the erase of a leftover kept copy can fail
while the wipe reports success. It needs a storage failure or a timeout, so it is rare.

## Findings

### 1. Major: with the switch on, a failed erase of the kept copy is swallowed and the wipe reports success
`shared/logic/src/commonMain/kotlin/com/yet1other/bit/wipe/SavedKeep.kt:52-66`

The entry `saved.keep.v1` is emptied only inside `beforeSeal()`, under the 1.5 s limit, and every error is ignored. No later
step touches it: `eraseKeys()` empties only the identity entry. If the entry still holds a copy and the read of the
choice fails, times out, or the write fails, the notes survive a wipe that ended as Done. The next launch restores them and
switches "Also erase" **off** (line 76), against the user's choice. So a failed read of the choice does not always
fall back to erase: it falls back to "leave the entry as it is".

Failure case: wipe with the switch off; at the next launch the notes are restored but emptying the entry fails
(line 78); the user switches "Also erase" on; second wipe, the write fails again. Normally the entry is empty, so
both conditions are needed.

Evidence, from a temporary probe test with a store that refuses writes to this entry:
`wipe finished=true entry left=true`, then `after=[Old note] eraseOnWipe=false`.

Test to add: that probe, expecting `WipeState.Failed`, or an empty entry. The erase belongs in a step that may fail,
unless this wipe has confirmed that the user chose to keep.

### 2. Minor: an interrupted wipe can lose the notes the user chose to keep
`SavedKeep.kt:47-49`, `AppWipeSteps.kt:23`

The choice is not stored with the marker. Killed after the marker and before the copy is written, the resumed wipe has no graph,
so it copies nothing and erases the database. The notes are gone and the switch is back to on. A copy slower than 1.5 s ends
the same way. Nothing tells the user. This fails to the safe side, and the PR text mentions the resume case, but the
Settings text promises "Kept after a wipe".

Evidence: probe test, switch off, marker present, no graph attached: `finished=true after=[] eraseOnWipe=true`.
If the copy was written before the kill, the resume keeps it (read only).

Test to add: that probe with the intended result written down.

### 3. Minor: Forward reports success when nothing was saved or sent
`feature/chat/.../sheet/forward/ForwardSender.kt:42-44`, `DefaultForwardComponent.kt:87`,
`core/data/.../saved/DefaultSavedMessagesRepository.kt:57`

The results of `save` and `sendText` are dropped, and the snackbar shows before either runs. `save` also refuses the whole batch
when one text does not normalize. The receiver does not reject a blank text, so a modified peer can send one.
Failure case: select three messages, one of them blank, forward to Saved messages: "Saved to Saved messages" shows, and none
of the three is saved. Read only.

Test to add: `save` of a valid and a blank text keeps the valid one, or the sheet reports a failure.

### 4. Minor: ADR-052 is not in the repository, and the documents still describe the old wipe
Eight source files point to "ADR draft 052", which exists only in the PR description. `docs/architecture/06-storage.md`
§6.6 does not mention the kept entry, and `AppWipeSteps.kt:31` still says that the store has no other entries.

This matters for M9. ADR-039 makes destroying the platform key a condition for a secure erase, and the kept copy lives in the store
that key protects. Both cannot hold, so the copy needs its own store or key. The ADR must decide this before
`KeyVault.wipeAll()` is written. The draft also calls the entry a Keychain item; §6.5 says KSafe keeps values in a
DataStore file, which is in iOS backups (encrypted, with a this-device-only key).

### 5. Minor: the wipe screen does not say that Saved messages stay
`core/resources/.../values/strings_wipe.xml:6-7`

With the switch off, the screen still asks "Erase everything?" and says nothing about the notes that stay. These can
include other people's texts with their peer codes. A user who switched it off months ago gets no reminder. The note
in Privacy does say it.

### 6. Minor: search does not find Saved messages
`feature/tab/main/.../search/store/SearchStoreFactory.kt:46`

The tab search reads only `chats()`, which is private chats. The filter for the Saved row in `ChatsStateMapper` is not
reached: no UI calls `ChatsComponent.onSearchChanged`. Failure case: search on Chats for a word from the newest
note gives "no results". Read only.

## Answers to the questions

**1. Wipe, switch off.** Kept: the text and author code of each Saved message, plus the switch itself. The database and its
WAL, SHM and journal files are deleted whole, so no other messages, outbox rows, peers, read marks, deleted-message rows or
free pages survive in them, including a given-up READ (ADR-030 amendment 2, item 8). The identity entry is emptied as
before. The author codes do show who the user talked to. Restored notes get the restore time, not their own. Settings,
the Android shortcut and the iOS quick action all end in the same `WipeService`, and a missing value reads as "erase".
Resume: finding 2. Failed read: finding 1. The limits of ADR-039 (old blocks on flash, surviving platform key) also
apply to the kept entry after it is emptied.

**2. Leaving the phone.** No path found. The chat has kind `SAVED` and no peer. The outbox, delivery, read, reaction and
delete queries that act on a message filter on `PRIVATE`, Live filters on `LIVE`, and `DefaultChatRepository` stops
send, typing and read marks earlier. Rows use `sender_seq` 0, so the private sequence does not move. The chat list, Outbox
and Forward targets do not mix it with private chats. A note leaves only when the user forwards it.

**3. Forward.** The recipient gets only the text, as a new message with a new id: no author, original id, time, reply or
forward mark. Both sides use the same 4,096-byte limit. An unreachable peer gets a normal Outbox entry. Blocking does not
exist until M5; Forward will need a check then.

**4. Schema.** Confirmed: no table, column or `.sqm` change. The chat row is inserted on first use, so an existing
schema 6 database needs no migration.

**5. Architecture.** Implementations are `internal`, bindings are in the module containers, and Forward is a `ChildSlot`
child with an `Output`. All new strings exist in en and ru. Lead-owned files changed: `core/domain/.../chat/Chat.kt` and
`core/domain/.../saved/SavedMessages.kt`, both declared in the PR as needing approval. Nothing changed in `core:common`, `gradle/`,
`build-logic`, `docs/` or `AGENTS.md`.

## What was run and what was only read

Run in a temporary worktree at `d1ff976`, now removed:
- `testAndroidHostTest` for `core:wipe`, `core:database`, `core:data`, `feature:chat`, `feature:tab:chats`,
  `feature:tab:settings` and `sharedLogic`: all passed.
- `:core:database:verifySqlDelightMigration`: passed.
- `ownership.py diff app-engineer d1ff976^1`: only the two `core:domain` files are outside the area.
- Two temporary probe tests in `WipeStepsTest` (findings 1 and 2), not kept.

Only read: everything else, including the iOS reset path, the UI and KSafe's behavior. No iOS tests and no phone run.

**Needs fixes: 1, 2, 3, 4** (5 and 6 can wait).
