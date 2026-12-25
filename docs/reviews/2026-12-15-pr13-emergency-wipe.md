# Review: PR 13, M9 emergency wipe (full pass)

Base `63c1290`, branch `pr13`. Checked against §6.6, §7.3-7.5 and ADR-039 with its 2026-12-15 amendment (branch
`docs/adr-039-040-wipe-voice`). The interim choices themselves (radio fence, identity overwrite) are not argued here.
SQLDelight 2.4.1 native driver and SQLiter 1.3.3 were read from the Gradle cache.

**Verdict: do not merge.** Finding 1 is the blocker the ADR-039 amendment names.

## Findings

1. **Blocker. `shared/logic/src/nativeMain/.../AppRoot.kt:110-122`, `NativeAppGraph.kt:42`: the old driver can open
   the new `app.db`.** `NativeSqliteDriver` makes both its pools lazily: `Pool(1)` for transactions and
   `Pool(maxReaderConnections = 1)` for reads. `Pool.borrowEntry` creates a connection on first use. SQLiter's
   `createConnection()` opens the same path with `CREATE_IF_NECESSARY` and runs the migration only when its counter is 0
   (`NativeDatabaseManager.kt:87`). So after the reset, the first borrow of a pool the old graph had not used yet
   opens whatever file is at the path now. Nothing closes or fences the old driver. Old code that can still run: the
   old `DefaultIdentityRepository` keeps its own scope, its `Ready` state and the old keys in memory. Its
   `combine(state, bluetooth.permission)` still calls `live.start()` and `runtime.start()` on the old graph. The old
   `DefaultMessaging` scope also keeps its timers.
   Failure case: launch with an identity and Bluetooth not granted, so the runtime does not start and no write happens.
   Wipe, then onboard in the new graph. Grant Bluetooth. If the old `IosBluetoothAccess` sees the change, the old
   runtime starts, and its first write opens a writer connection on the new `app.db`. Its reads may come from the old
   inode or the new file. The old runtime then writes into the new database. Even without that chain, any old write
   whose pool was still empty lands in the new file.
   Test (nativeTest): open driver A at a path and run one query only. Unlink the files, then open driver B at the path
   and create the schema. Run an insert through A and assert that B sees no row. Today B sees the row.
   Fix: stop the old graph before `newGraph()`. That needs `MeshRuntime.stop()`, a stop for `DefaultIdentityRepository`
   / `LiveRecording`, and the old driver closed, or wrapped in a generation fence that throws before it borrows. Close
   it after the stop, so that no old coroutine crashes the app.
2. **Major. `shared/logic/.../wipe/RadioSwitch.kt:72-76`: events already buffered are still delivered after the
   fence.** `inbox` is `Channel.UNLIMITED` and `fence()` calls `inbox.close()`. A closed channel still hands out what it
   holds. Failure case: a `DataReceived` is queued while the owner dispatcher is busy. The fence runs, and the old
   runtime still processes the packet afterwards: a database write, a delivery ack attempt. Use `inbox.cancel()`. Test:
   deliver an event, fence, then collect; expect nothing.
3. **Major. `RadioSwitch.kt:61-70, 84-101`: check-then-act against the fence.** `command`, `write` and `deliver` read
   `fenced` on the runtime and Default threads, and `fence()` runs on main. Failure case: `connect(ref)` passes the
   check. Then `fence()` empties `links` and disconnects, and only then does `platform.connect(ref)` run. The new link is
   up, its `CentralConnected` is dropped, and nobody disconnects it. On iOS, after `next()`, that old link's events go
   to the new generation's runtime. The same race lets one `write` or `startAdvertising` through after the fence. A
   CoreBluetooth peripheral also cannot disconnect a central (`disconnect` of a `CentralConnected` ref). Fix: a lock
   around check and act, or fence in the platform radio. Also tag events with the generation that saw the link open.
   Test: a fake radio that blocks inside `connect`, fence meanwhile, then assert a disconnect follows.
4. **Major. `shared/ui/.../wipe/WipeContent.kt:304-312` with `DefaultWipeComponent.kt:35`: a hold survives an Android
   configuration change.** `retainedComponent` keeps the component, so `doOnDestroy` does not run. The composition is
   disposed and the gesture coroutine is cancelled inside `waitForUpOrCancellation()`, so `release()` is never called.
   Failure case: the user presses, the phone rotates (or the dark theme or window size changes) at 1 s, and the user
   lets go at 2 s. The new view never saw the press, so it sends no release, and the wipe starts at 3 s. A key hold that
   loses focus before KeyUp does the same. Fix: release in a `finally` in the gesture, or on `onDispose` of the button.
   Also release on `doOnStop` / `doOnPause` in the component. Test: start the hold, recreate the UI (or stop the
   lifecycle), advance 3 s, and assert the state is not Erasing.
5. **Major. `DefaultWipeComponent.kt:42-46`, `DefaultRootComponent.kt:57,68`: Close from Failed keeps the marker, so
   the next launch erases new data without a hold.** Failure case: a resume at launch fails at Files or SystemTraces.
   By then the keys and the database are gone, so the user sees C11 Failed, taps Close and onboards. They create a new
   identity and chat. At the next launch `resumeIfMarked()` erases all of it with no hold and no notice. Pick one:
   allow no Close while the marker exists; retry the failed steps when C11 is dismissed; or block onboarding while
   `WipeState.Failed`. Test: a failed resume, then Close, then `IdentityRepository.finish()` must be refused. Or assert
   that the slot cannot be dismissed.
6. **Minor. Saved state after a resumed wipe.** Android restores the activity's saved state after a kill during
   Erasing: the stack config, chat ids and panel configs from before the wipe. The wipe slot also comes back (key
   "wipe", `WipeConfig` serializable). iOS restores from `NSCoder` the same way. Nothing secret is in it, but these are
   traces of the old app on the first frames of C1. When `resumeIfMarked()` returns true, drop the restored state:
   `StateKeeperDispatcher(null)` on iOS, and on Android a flag that the root ignores the saved stack. The recents
   snapshot stays until the first frame; note it for the device checklist.
7. **Minor. `core/wipe/.../FileWipeMarker.native.kt:36`, `FileWipeMarker.android.kt:19`: how durable the marker is.**
   `fsync` on the file does not sync the new directory entry, and on APFS it does not flush the drive cache
   (`F_FULLFSYNC`). A kill is covered either way. A power loss or forced reboot right after the hold can lose the
   marker while the keys step has already run on another file. Add `fcntl(fd, F_FULLFSYNC)` on Apple and fsync the
   parent folder on both platforms. `mkdirs()` on Android is unchecked.
8. **Minor. Entry points (`MainActivity.kt:38,58,64`; `iOSApp.swift`).** `MainActivity` is exported (LAUNCHER), so any
   app can send `com.yet1other.bit.action.EMERGENCY_WIPE` and open C11 over the user's screen. It cannot start a wipe
   (the hold is still needed), but C11 can be used as a nuisance or a lure. `handle(intent)` in `onCreate` also runs
   again after a rotation and reopens a C11 the user had closed: check `savedInstanceState == null`. On iOS the quick
   action only opens C11, and `openUrl` goes to the debug links only, which have no wipe command. A cold start works:
   `willConnectTo` runs after `didFinishLaunching` and resume has run in `AppRoot.init`. A deep link cannot open C11.
9. **Minor (cross-PR). `NativePlatformWipe.kt:43`, `AndroidPlatformWipe.kt:20`: the folder list.** PR 11 adds
   `noBackupFilesDir/voice-drafts` and `Application Support/voice-drafts`. Neither is in the wipe's list, so whichever
   PR merges second must add them. The voice drafts are deleted only at the first recording of a process, so a draft
   left by a crash survives the wipe today.
10. **Minor. Ownership.** `core/domain/.../wipe/WipeService.kt` and `settings.gradle.kts` are lead-only. `core/wipe/` is
    in no area of `.claude/ownership.json`, so no agent can maintain it. The lead should assign it.

## Checked, no finding
- §6.6 order: Marker (written and synced) runs before StopRuntime. A failed step returns before any later step and
  leaves the marker. Every step can run twice: unlink treats ENOENT as success, the overwrite repeats, the fence is
  idempotent, and a missing folder counts as done.
- §7.5: resume runs before the database and the vault open. On iOS that is `AppRoot`'s `graph` initializer, after
  `secrets`, `radios` and `wipe`, and before `nativeDatabaseVersionCheck`. On Android it is `startAndroidApp`, before
  `androidDatabaseVersionCheck`, and every graph access goes through `start`.
- The hold: `holdStarted` / `holdReleased` and the ticks all run in `MainScope`, so a release cannot interleave between
  the last tick and `erase()`. Once Erasing has started, a release is ignored. A closed screen (the component
  destroyed) releases the hold.
- Shared secret store from the old graph: the only write is `createIdentity`, reached only from onboarding. The old
  onboarding is destroyed with its root. No notifier exists on iOS.
- Component tree: the C11 slot is owned by the root, `handleBackButton = false`, and the component's own
  `PRIORITY_MAX` callback swallows back while Erasing. The Settings → panel → tab → root outputs follow AGENTS.md.
- Logging: only `step.name` and the exception class. The exception messages (errno, counts) are not logged.
- Wording: no app text calls the wipe secure ("Erase all chats and your identity. You cannot undo this.").

## Requests to other owners
- **protocol-engineer (vault):** `suspend fun KeyVault.wipeAll(): KeyVaultResult<Unit>`. It removes every
  `SecretStore` entry and the platform key behind it (the Android Keystore alias, the iOS keychain item), and is
  idempotent. For that, `SecretStore` needs `suspend fun clear()`. It replaces `AppWipeSteps.eraseKeys`.
- **protocol-engineer (messaging):** `suspend fun MeshRuntime.stop()`. It cancels the runtime scope and every child
  (links, sessions, delivery, announces), stops scan and advertising, and closes links. It returns only when no further
  database write or radio command can come. It is idempotent, and `start()` after `stop()` does nothing.
- **app-engineer (data/database):** a graph-level stop for the iOS reset that `AppRoot.reset()` calls before
  `newGraph()`. It stops `DefaultIdentityRepository` and `DefaultLiveRepository` (cancels their scopes), then closes
  the `SqlDriver`, or fences it so that no new pool connection can open (finding 1).

## Re-review of the fixes (2026-12-15, lead, head 9389ae2)
Read from the diff: commits 6bc0bfb, fbcc1ff, e950276, 01d31fc and 6b167c8. CI is green on Android and iOS, and the
iOS job runs `NativeDatabaseGateTest`. No local run.

**Verdict: merge, once Ruslan confirms the Failed-screen behaviour (point 5). Findings 6-9 stay open as follow-ups
before the combined device run.**

1. **Finding 1, fixed.** `DatabaseGate` wraps every driver of a graph. After `seal()` no statement, query or transaction
   reaches the inner driver, so its pool never opens a connection. `wrap()` also refuses new drivers. The order in
   `pass()` (count, then check) and in `awaitIdle()` (seal, then wait for the count) is sound. Sealing instead of closing
   is right: closing under an open transaction would crash. Such a transaction can still commit, but only to the
   unlinked files its connection already holds, never to a new `app.db`. The native test is the review's case.
   Residual (minor): old code that catches the `CancellationException` and retries in a loop would spin until the
   process ends on iOS. Nothing found doing that, but `MeshRuntime.stop()` removes the case.
2. **Findings 2 and 3, fixed with a stated gap.** The inbox is cancelled, events are filtered by the fence, and a
   racing connect, scan or advert undoes itself. One segment of a racing write, and a CoreBluetooth central's later
   events, can still reach the new generation as events for an unknown link. That is acceptable until
   `MeshRuntime.stop()` (ADR-039).
3. **Finding 4, fixed.** A lifecycle pause releases the hold, the button releases in `finally`, on focus loss and on
   leaving the composition, and the test covers pause and resume.
4. **Lead-owned files:** no new ones beyond the first round.
5. **Finding 5, product decision for Ruslan.** Once a step fails, C11 cannot be left by Close, Cancel or back. The only
   way out is a hold that finishes, and the wipe is retried at every launch. It is safe: nothing can be onboarded over
   a marker, and nothing is erased without a hold. The cost: on a phone where a step keeps failing (a full disk, say),
   the app shows only C11 until the wipe succeeds or the app is uninstalled. It also has to be decided whether
   "Wipe did not finish" should say that.

Open, not requested in this round: finding 6 (saved state after a resume, `F_FULLFSYNC` and folder fsync for the
marker, the unchecked `mkdirs()`, the exported shortcut intent, `handle(intent)` after a rotation), and the
voice-drafts folders for whichever of PR 11 and PR 13 merges second.

## Ruslan's decision (2026-12-15)
Point 5 is accepted: C11 cannot be left after a failed step. PR 13 may be merged once this text is in:
- `wipe_failed_title`: "Wipe did not finish" / "Удаление не завершено" (unchanged).
- `wipe_failed_body` (en): "Some data is still on this phone. Hold the button again to retry. If it keeps failing,
  free up storage or delete the app."
- `wipe_failed_body` (ru): "Часть данных ещё осталась на этом телефоне. Удерживайте кнопку снова, чтобы повторить.
  Если не получается, освободите место или удалите приложение."
No text may say or suggest that deleting the app erases everything: on iOS, Keychain items survive an uninstall (see
the ADR-039 amendment of the same day). Findings 6-9 are done before the combined device run.

## Second re-review (2026-12-15, lead, head 6d72661)
Read from the diff: 32c942e (voice drafts) and 6d72661 (text), and the merge ad246f4 of main with PR 11. CI is green on
Android and iOS. No local run.

**Verdict: merge, with Ruslan's OK.** Findings 6-8 stay open, to be done before the combined device run.
1. **Finding 9 (voice drafts), fixed.** Android empties `noBackupFilesDir/voice-drafts` but keeps the folder that holds
   the marker. iOS empties `Application Support/voice-drafts`, never Application Support itself. Both have tests.
   Minor: the folder name is written twice, in `core:audio` (`AndroidDraftFolder.FOLDER`, `NativeDraftFolder.FOLDER`)
   and in `shared/logic`. A rename on one side would make the wipe miss the drafts with no failing test. Follow-up: one
   constant in `core:domain` (`VoiceFormat.DRAFTS_FOLDER`) that both use, because the iOS release does not link
   `core:audio`.
2. **The Failed text** is Ruslan's wording, in English and Russian. No text promises that deleting the app erases
   everything.
3. **The merge** keeps both `projects.core.wipe` and `projects.core.audio`, and the settings include both modules.

## Re-check of 07c69fe (2026-12-15, lead)
**Ready to merge.** `VoiceDrafts.FOLDER` in `core:domain` is now the only "voice-drafts" literal in the tree. The audio module
(Android and Apple) and the wipe (Android and Apple) use it, and both wipe tests refer to it. `core:domain` is linked into
the iOS release, which does not link `core:audio`, so the wipe keeps the name there too. CI is green on Android and
iOS. Findings 6-8 remain required before the combined device run.

## Findings 7 and 8: `fix/wipe-leftovers` (2026-12-22, `7cf34ae8..72e3bf08`, 2 commits)

**Verdict: merge.** Finding 7 is fixed. Of finding 8 the repeated intent is fixed; the other half is still open (below).

### Finding
1. **Minor, open since finding 8, not made worse. `AndroidManifest.xml` (`MainActivity`, `exported="true"`), `MainActivity.kt:49`.**
   Another app can still send `com.yet1other.bit.action.EMERGENCY_WIPE` and put C11 over the user's screen, as often as it
   likes: `onNewIntent` always answers. It cannot wipe, the hold is still needed. The branch does not say that this half
   stays. Either accept it in ADR-039 or fix it. Test: an intent with this action from another app opens nothing.

### Marker, by reading unless noted
- No path passes the step without a marker. A folder that cannot be made, a write or a file sync that fails still throws,
  and nothing is erased then. Only the folder's sync is best effort, and it is logged by type or errno, without the path.
- No wipe that worked before fails now. `F_FULLFSYNC` refused falls back to `fsync`, which was the only call before. The new
  Android check throws only where `FileOutputStream` would have thrown one line later. Folder not readable: tests on both
  sides, run. `FileChannel.open` and `toPath` need API 26, minSdk is 29.
- Durable before anything is erased: `WipeEraser` runs Marker to its end first, and the folder is synced inside it. If the
  folder's sync fails, a power loss can still lose the marker, as before; the KDoc says so.
- After the delete the folder is synced before `afterWipe`, so before a new identity can exist. The same best effort applies.
- Descriptors: closed on every path (`use`, `finally`, and `close` when the open worked). `errno` is read before `close`.
- `F_FULLFSYNC` on a folder: works on this Mac's APFS (a small script). Not tried on an iPhone.

### `isNewLaunchRequest`, by reading; its three unit tests ran
| Way in | Result |
|---|---|
| Shortcut, cold start or running app | A static shortcut starts with CLEAR_TASK: a new activity without saved state. Opens C11 |
| Shortcut after a process death | The same, the old task is cleared |
| Intent without CLEAR_TASK to a task whose process died | `onCreate` with saved state ignores the old intent, `onNewIntent` answers the new one |
| Rotation, return after a process death | Ignored; a C11 that was open comes from the saved state |
| Recents, task finished before | Ignored (LAUNCHED_FROM_HISTORY) |
| After a finished wipe | `restart()` starts with an intent without the action. No C11 |
| Resumed wipe at a start by the shortcut | Finished: C1 with C11 over it, as before. Failed: only C11, the intent is not read, as before |
| Debug links | Cold start through `onCreate`, running app through `onNewIntent`. Not repeated after a rotation any more |

### Checks run (scratch copy of 72e3bf08)
`:core:wipe` 12 host and 11 iOS simulator tests, `:sharedLogic` 83 host tests, 0 failures. `:androidApp:assembleDebug` and
`:sharedUI:compileKotlinIosSimulatorArm64` pass. Ownership: `core:wipe`, `shared`, `app` and `docs/areas/app.md`, all of the
app-engineer. Two commits, one change each.

### Not checked
A phone: the shortcut, Recents and process death on Android, a folder sync on Android itself (its tests run on a desktop
JVM), a real power loss. No test fails when the folder's sync is taken out; that cannot be seen without a power loss.

## Hold button and other apps' windows: `fix/wipe-obscured` (2026-12-23, `dca4705f..e8ac2254`)
Verdict: **merge**. Four minor findings, all about words or a rare state.

### Asked about, by reading
- **`false` comes in every way C11 can go.** `HideOtherWindows` sits in `WipeContent` itself, so both places that show C11 have it, and
  `DisposableEffect` ends with Close, Back, a new root after the wipe, a changed root after a failed resume, and a recreated activity
  (the old window gets `false`, the new one `true`). `LaunchContent` and `RootContent` swap without an animation, so no two C11 overlap on one window.
  When the process ends, the window ends with it. Four tests cover these ways with a recorder in place of the window.
- **No Android version crashes on the call.** Below 12 (API 31) it is not made; minSdk is 29. From 31 it needs `HIDE_OVERLAY_WINDOWS`, which is
  in the manifest of the app, is granted at install, and is held by a test. A context without an activity makes no call.
- The touch guard: read against Compose 1.13.0 and the input code of Android. The refused touch is consumed before the hold sees it.
  Removing "consumed" from the hold, or the reset of the line, each fails a test.

### Findings
1. **Minor. `039-wipe-interim.md`: "The wipe gesture on the title uses the same guard."** No such use is in the code: `refuseCoveredTouches` is
   called in `WipeContent.kt` only. Write it when the gesture exists.
2. **Minor. The KDoc of `refuseCoveredTouches` promises "what `filterTouchesWhenObscured` is for a View".** From Android 14 that flag also hides
   the view from services that are not accessibility tools; ours does not. A hostile service with accessibility rights can hold the button.
   Compose has `isSensitiveData` for this. Needs a decision, not a fix here.
3. **Minor. The line can show at the wrong time.** The refusal does not look at whether the button is enabled: a covered touch during the erase
   shows "Close it to erase", and the line stays on the Failed screen until the next good hold.
4. **Minor. Android 10 and 11, a window that comes in the middle of a hold** does not end the hold: the system marks a touch when the
   finger goes down and keeps that. ADR-039 says "may"; `aWindowThatComesOverTheButtonReleasesTheHold` shows a case the system does not make.

### Checks and what is not checked
At `9e437066`: `:sharedUI` 53 host and 68 iOS simulator tests, 0 failures. The two commits after it were read, **not run**, because the Mac was
overloaded. No phone: the real call on Android 12 and later, a real overlay, TalkBack.
