# Review: fixes for PR 18, findings 1-3 (wipe clear, resumed copy, Forward result)

Branch `worktree-agent-ab7e70775e4e5d31b`, `b5073d3..996f7eba` (a12ac557, 385967f0, 996f7eba; 35 files). Reviewed 2026-12-16.

## Verdict

**Merge.** The three findings are fixed, and the tests catch every mutation tried. I found no path where a failed clear, a late copy or
a kill ends as Done with a copy the stored choice said to erase. Finding 1 is an older crash, confirmed here. It should be the next
task, but this branch did not cause it. Findings 2-5 are minor.

## Findings

### 1. Major, older than this branch: a resumed wipe that fails after the seal crashes the app at every launch
`shared/logic/src/androidMain/.../wipe/AndroidWipe.kt:43-48`, `AndroidAppStart.kt:27-37`,
`shared/logic/src/nativeMain/.../AppRoot.kt:65-75`, `core/database/.../di/DatabaseBindings.kt` (`provideDatabase`)

- Path: `resumeIfMarked()` returns false, so `database.next()` is skipped. `startApp` still builds the graph over the sealed gate.
  `keep.attach(it.savedMessages)` asks for the database, the gate answers `Failed`, and `provideDatabase` throws.
- Android: the exception leaves `app.start` in `MainActivity.onCreate`. iOS: it leaves the initializer of `AppRoot`. Nothing catches it.
- Failure case: a folder in step 4 cannot be emptied. Every launch retries the wipe, fails and crashes. C11 "Wipe did not finish"
  never shows, so the user cannot hold again and does not learn what is left.
- Evidence: a probe on the host got `IllegalStateException: database driver`, cause `database sealed by the emergency wipe`. The
  uncaught path on each platform is from reading.
- This branch: slightly more likely in one case (the copy fails or is slow, and the second clear fails, after the seal). Less likely in
  another: with a store that refuses all writes the first clear now fails before the seal, so the app opens and shows C11.
- Smallest fix: after a failed resume also call `database.next()`, and leave the radio fenced. `RootComponent` already opens C11 for
  `Failed`. The catch: if `app.db` was already deleted, the new graph makes a new one, so the retry clears the kept copy (probe:
  kept before the retry, gone after it). That is safe but breaks ADR-052 rule 4, and C1 is reachable behind C11. The cleaner fix is a third
  `AppStart` state that shows only C11 and builds no graph, as for the newer database.
- Test to add: a resume that fails in `deleteFiles`, then the launch path, expecting `WipeState.Failed` and no exception.

### 2. Minor: a restore that cannot clear the entry later overrides the user's "erase"
`shared/logic/src/commonMain/.../wipe/SavedKeep.kt`, `restore`

Failure case: after a wipe the notes are restored, but `put(ENTRY, "")` fails. The user switches "Also erase" on. The next launch
restores again, adds duplicates and switches the setting **off**. The next wipe then keeps the notes.
Evidence: probe, `eraseOnWipe=false notes=[Old note, Old note]`, and the copy is there after the wipe. It needs a failed write and a
relaunch. The first half of this was in the old finding 1.
Fix: if the new database already has a value for the setting, the restore has run before: only clear the entry.
Test to add: that probe, expecting the setting to stay on and one note.

### 3. Minor: an `Error` during the copy stops the wipe before the keys go
`SavedKeep.kt` (`copy`, `catch (_: Exception)`), `core/wipe/.../WipeEraser.kt`

The copy is not capped and is held in memory several times (list, Base64, JSON, ciphertext). An `OutOfMemoryError` is not an
`Exception`: the app crashes with the identity and the database still there, and the resume meets the same notes again. Rule 3 says the
erase wins. Evidence: probe with an error thrown in the read, `app.db` and the marker stay and the error leaves `resumeIfMarked`.
That a real phone runs out of memory is unlikely and not tested. Fix: catch `Throwable` in `copy`, except cancellation.

### 4. Minor: a Forward result can be lost without a notice
`feature/chat/.../DefaultChatComponent.kt:108` and `onForwardOutput`

The result now comes later than the tap, through a `SharedFlow` with no replay. If the Activity is being recreated at that moment, or
the chat was closed, "Could not forward" never shows. ADR-052 says that Forward says so when it failed. `docs/areas/app.md`
documents the closed chat, not the rotation. The window is short. Read only.
Test to add: complete the result with no collector, then collect, expecting the notice.

### 5. Minor: the Android reader has no test
`core/database/src/androidMain/.../driver/AndroidDatabaseFiles.kt`, `androidSavedToKeep`

The shared SQL is tested over JDBC, and the iOS reader is tested on the real driver, WAL included. The Android reader is only read: the
code looks right. If it failed on a phone, the wipe would silently erase notes the user chose to keep. Add to the combined device run:
switch off, write a note, wipe at once, and check that it comes back.

## Answers

**1. "Success means erased".** Holds. KSafe 3.3.2 source, the same common and DataStore code on Android and iOS: `put` queues the write
on one unlimited channel with one consumer, and returns only after DataStore's `edit` has committed. A cancelled `put` stays in the queue,
so a clear sent later lands later, or replaces it in the same batch. A failed write throws to the caller. So the engineer's claim is
right, and the test fake behaves the same way. A failed first or second clear ends as Failed with `app.db` and the marker still there. The late
read cannot write, because the write is outside it. Two wipes in one process: `clear` cancels a running restore; if it had not
finished, the notes are lost, which is the safe side. "Durable" means against a kill, not a guarantee against power loss.

**2. Resume.**

| Killed | Switch off | Switch on |
|---|---|---|
| after the marker, after the clear, during or after the copy, after the seal, after the keys | cleared, then copied again from `app.db`: kept | erased |
| after `app.db` went, before its side files | copy stays, side files deleted | erased |
| after the deletes, before the marker goes | copy stays | erased |

- The seal now comes before the copy, not after it. That is better: no note can be written during the copy.
- `app.db` never existed: an old copy would stay. I found no way to get there with the choice on "erase", since that choice lives in
  `app.db`, and the copy then comes from a finished wipe with the switch off. Safe.
- `app.db` cannot be deleted: the step throws, the side files stay, and the wipe ends Failed. A hold retries it. At a launch, finding 1 applies.

**3. Read-only connection.** It sees rows that are only in the WAL, also after a kill with no `-shm` file. It can create `-shm` and an
empty `-wal` beside `app.db`, so "never creates the file" is true only for `app.db`; step 3 deletes both. It is always closed. A
corrupt file throws and a newer schema gives null: both erase, and neither fails the wipe. A read that hangs costs 1.5 s.

**4. Restore.** Not while the marker exists. `SavedKeep` still saves all notes in one transaction, so a kill gives duplicates, not loss; only
Forward saves one text at a time. Ignoring `false` is right: the valid texts are stored, and a retry would only repeat them.

**5. Forward.** The notice comes after storing. Sending lives in an app-scoped class and goes on when the sheet or chat closes. A double
tap sends once. No sheet state is in a store. The `Deferred` is only passed through the `Output`, never saved, so a configuration change is
safe; after process death the texts not yet stored are lost without a notice. The en and ru texts exist and match.

**6.** Finding 1.

**7.** The ownership check, run on the branch, is clean. No new log line; a failed step logs its name and the exception class only.

## Run and read

Run, in a temporary worktree at `996f7eba`, now removed:
- `testAndroidHostTest`: `core:wipe` 10, `core:database` 54, `core:data` 51, `feature:chat` 116, `sharedLogic` 36. All passed.
- `iosSimulatorArm64Test`: `sharedLogic` 1 (wipe folders only, nothing of `SavedKeep`), `core:database` 12. All passed.
- Mutations, all caught by `WipeStepsTest`: first clear's failure swallowed (1 test fails); second clear skipped after a timeout
  (1) and after any failure (2); restore while the marker exists (1); clear even when `app.db` is gone (2).
- Four temporary probe tests (findings 1-3), and a WAL check with desktop SQLite in read-only mode.

Only read: KSafe's source, both platforms' launch paths, `androidSavedToKeep`, the UI and the texts. No phone run.

**merge** (finding 1 as the next task; 2-5 can follow)

## Re-check of the fixes for findings 1-3 (2026-12-16, lead, 9593a996)
Read from the diff: 65756b71, 2267b713, 9593a996. **Merge.**
- **Finding 1, fixed.** Android and iOS share `launchApp`. A resumed wipe that fails gives `AppStart.WipeUnfinished`: only C11, no
  graph, the database sealed and the radio fenced, through recreation and relaunch. With no graph there is no new `app.db`, so
  the retry keeps the copy (ADR-052, rule 4).
- **Finding 2, fixed.** The notes, the switch and a mark are written in one transaction, once per database. A choice the user has made
  since is never changed. This is better than the fix suggested above, which would lose the notes when the user sets
  the switch before a late restore.
- **Finding 3, fixed.** Only a cancellation leaves `copy`; everything else ends in a clear.
- **Open:** finding 4, and finding 5 with `MainActivity`, `AppRoot.reset()` and `IosApp`, which have no test. The combined run needs: a wipe
  with the switch off, a wipe killed halfway, and a resumed wipe that fails at launch and is then finished by a hold.
