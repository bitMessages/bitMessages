# ADR-039: Emergency wipe before a runtime stop and a vault wipe exist (interim)

Status: Accepted 2026-12-15 as an interim (M9, PR 13). Not device-verified. M9 is not done while this ADR is in force.

## Context
M9 must stop the runtime and erase every secret before the database goes (§6.6). Neither `MeshRuntime.stop()` nor
`KeyVault.wipeAll()` exists, and iOS does not let an app end its own process.

## Decision
Until both APIs land, the wipe:
- fences the platform radio in generations (`RadioSwitch`: later commands and events are dropped, scan and advertising
  stop, open links are closed) and stops the Android foreground service;
- overwrites the identity entry of the secret store with an empty value, which the vault reads as Absent;
- unlinks the database files under the open connection.

After the wipe, Android starts a new process; iOS builds a new graph and root over the same secret store and drops the old
root. The marker and the resume at launch follow §6.6 and §7.5 unchanged.

## Consequences
- On iOS the old runtime stays in memory, fenced off the radio, until the process ends. It must not reach the new
  database or the shared secret store; a review checks this before the merge.
- The platform key behind the secret store (Android Keystore alias, iOS keychain item) survives, and so may an old
  copy of the encrypted entry on flash. That is not an erase in the M9 sense.
- Required before M9 is done: `KeyVault.wipeAll()` (every entry and the platform key) and `MeshRuntime.stop()`
  (core:messaging). Then the overwrite goes, and the fence stays as a safety net.

## Amendment (2026-12-15, the developer): not a secure erase before M11
While `app.db` is unencrypted, overwriting the identity entry and deleting files is not a secure erase: flash storage can
keep old blocks, and a forensic read may recover messages and keys. The wipe becomes a secure erase only as a
crypto-erase: the database is encrypted (M11, SQLCipher, ADR-006) and the wipe destroys the platform key that protects
the database key and the identity (Android Keystore alias, iOS keychain item). **M9 counts as done only with M11 and
that key destruction**, besides `KeyVault.wipeAll()` and `MeshRuntime.stop()`. Until then the app and its texts must not
call the wipe secure.

The iOS reset must not let the old graph reach the new database: if the old SQLDelight driver can open a new
connection on its own (a pool) at the same path, it would write old data into the new `app.db`. This check blocks the
merge of PR 13.

## Amendment (2026-12-15, the developer): Keychain items survive an uninstall on iOS
Deleting the app on iOS leaves its Keychain items, so the identity key survives a reinstall. `KeyVault.wipeAll()` therefore
comes with a purge at the first launch after an install: a fresh-install flag kept outside the Keychain (in the app's
container, which an uninstall removes). When the flag is missing, every Keychain item of the app is deleted before the
vault is read, and then the flag is written. Android needs no purge, because an uninstall removes its Keystore aliases. No
app text may promise that deleting the app erases everything. M9 also waits for this purge.

## Amendment (2026-12-15, the lead): session keys in memory after the iOS reset
On iOS, the old graph's `SessionManager` still holds its transport keys, and any keys kept for an unconfirmed message 3
(review 3.5, finding 12), until the process ends. The keys are never zeroed. Nothing can use them, because the radio
fence drops all traffic and the keys never reach a store, but they stay readable in the process memory.
`MeshRuntime.stop()` must therefore also zero and drop every session key. Until it does, this is a known gap of the
interim. Android ends its process, so the gap is iOS only.

## Amendment (2026-12-16, the lead): Saved messages that the user keeps
With "Also erase Saved messages" off, a copy of them outlives the wipe. It may not be what keeps the platform key alive, so it
moves to its own store and key; see [ADR-052](052-saved-messages.md). The key destruction above is unchanged.

## Amendment (2026-12-22, the lead, from Ruslan's order): the wipe gesture on the title of Chats
A long press of 0.5 s on the title "bitMessages" starts a countdown of 5 s. The finger may lift. A snackbar shows the seconds and
Cancel, with a strong haptic each second. At zero the wipe of Settings runs, with every rule of this ADR; it is a second way
to start it and changes nothing about what is erased. "Also erase Saved messages" counts as set in Settings.

- **The countdown runs in `core:wipe`, like the hold,** with the monotonic clock. `WipeService` gets `countdownStarted()` and
  `countdownCancelled()`, and `WipeState` gets `CountingDown(secondsLeft)`. A screen that is recreated can never start a
  wipe by itself. Hold and countdown exclude each other: the one that runs wins.
- **What stops it, with nothing erased:** Cancel, a swipe on the snackbar, Back, a component that is destroyed, and **the app leaving
  the foreground** (`onStop` of the component's lifecycle: a dark screen, another app, a lock). It does not go on when the app
  returns. The stop happens in the `onStop` call itself, not in a collector that may run after a resume.
- The Chats component owns the countdown and shows it from `WipeService.state`. It is no dialog and no Store state.
- While rows are selected or the search is open, the title is not there and neither is the gesture.
- At zero the app shows the wipe screen (C11) with the steps, so a failed step has its message and its second try.
- The title has a label for screen readers that names the long press. The design shows no hint on the screen; Settings stays
  the way that explains itself.

Tests: zero erases once; each way to stop, also at the last tick; `onStop` followed at once by `onStart`; a rotation; a second long
press while it counts; the hold screen opened during a countdown. On the phones: the haptic, and the screen turned off mid-count.

## Amendment (2026-12-22, the lead): the marker on disk, and who can open C11
- The marker is synced before anything is erased: `F_FULLFSYNC` on Apple (`fsync` where it is refused), `fsync` on Android. Its
  folder is synced too, after the marker is made and after it is deleted: a deleted marker that came back after a power loss would
  wipe the next identity. The folder sync is best effort, a device that refuses it still wipes.
- **Accepted:** on Android `MainActivity` is exported, so another app can send the shortcut's action and put C11 over the app. It cannot
  wipe, the 3 s hold is still needed. A target that is not exported would need an activity of its own and could break shortcuts
  that are pinned already. The wipe gesture on the title is not reachable this way.
- **The hold button takes no touch through another app's window** (Ruslan, 2026-12-22), as `filterTouchesWhenObscured` does for a View:
  `refuseCoveredTouches`. C11 then says why, because a screen dimmer covers it too. A window elsewhere on the screen does not count.
  Close and Cancel always work. The wipe gesture on the title gets the same guard when it is built (W4). While C11 is
  shown on Android 12 and newer, other apps' windows are hidden altogether (`setHideOverlayWindows`, the normal permission
  `HIDE_OVERLAY_WINDOWS`, no prompt). On Android 10 and 11 a window that appears in the middle of a hold may be marked only
  at the next touch. Not checked on a phone.
