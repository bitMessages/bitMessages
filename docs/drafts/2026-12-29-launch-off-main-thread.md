# Draft: the launch leaves the main thread

2026-12-29, app-engineer. Not started. The lead chose a branch of its own after `app/db-encryption`.

## Why

`AppLauncher` runs the launch in its constructor, in `runBlocking` on the main thread. A good key costs one read. The bad cases wait:

| What | At most |
|---|---|
| Opening with a key that does not open: three reads | about 2 s |
| Opening, a key store that does not answer (`AppLauncher.BLOCKED_MILLIS`) | 4 s |
| Resumed wipe, a key store that does not answer (`AppWipeSteps.KEY_WAIT_MILLIS`) | 3 s |
| Resumed wipe, the notes that are kept: clear, copy (`SavedKeep.KEEP_MILLIS`, 2.5 s), clear after a failure (`AppWipeSteps.COPY_MILLIS`) | 7.5 s |
| Resumed wipe, each of the two key stores that does not answer the erase (`AppWipeSteps.STORE_MILLIS`) | 5 s |
| Resumed wipe, the version read before the copy | about 2 s |
| Resumed wipe, deleting the files | not limited |

Together they can pass 5 s, the limit of an input ANR. The times are read from the code, not measured.

## Goal

The main thread never waits for the launch. Until the answer Android shows its splash and iOS an empty frame in the color of the launch screen.
The graph and the component tree are still made on the main thread.

## AppLauncher (shared/logic)

- `AppStart.Opening`: no answer yet. No graph, no component tree.
- The constructor starts the launch in a scope on the main dispatcher; the work inside runs on `Dispatchers.Default`.
- `askAgain()`, `openAfterWipe()` suspend. All of them share the one `Mutex` with the launch, so a caller during the launch gets its answer.
- `suspend fun answered(): AppStart` waits until the state is not `Opening`.
- `onOpened` stays: it may come before the answer.

## Android

| File | What waits for the answer |
|---|---|
| `MainActivity` | `retainedComponent`, `setContent`, the start link, the wipe shortcut, `countStarted` |
| `BitMessageApplication` | `start` may be `Opening`; `graph` only after `Ready` |
| `MeshServiceHost` | `appReady` and `turnOffInBackground`; inside `goAsync` or after `goForeground`, which already comes first |
| `MessageActionReceiver` | `actions()`; inside `goAsync`, within the limits of `ActionBroadcast` |
| `MeshSystemStart` (shared/logic) | `appReady` becomes suspend |

- The splash stays with `setKeepOnScreenCondition { start is Opening }`.
- Order in the activity: `super.onCreate`, then the answer, then `retainedComponent` with the saved state that `onCreate` got, then the start link or the
  shortcut, then a link that came by `onNewIntent` meanwhile. The newest link wins.
- To check first: that `retainedComponent` may be called after `onCreate` and still finds its saved state, and what an activity does that is stopped,
  turned or killed before the answer. State that was restored and not used yet must be saved again.

## iOS

| File | What waits for the answer |
|---|---|
| `AppRoot` | `launch` (null until then), `openWipe`, `openLink`, `saveState`, `unlocked`, `reset` after a wipe |
| `IosApp` | `mainViewController` draws the empty frame while `launch` is null; `answerNotification` waits inside `IosBackgroundTime` |

- Order: `restoreState`, `start`, the answer, then the tree with the restored state and the newest link, then the quick action.
- `saveState` before the answer gives back the state that was restored, or the app forgets its screens.
- After a wipe C11 stays on screen until the new root is there.
- `UnlockGate` stays in front of all of it: nothing is made before the first unlock.

## Tests

- `AppLauncherTest`: the main thread is free while the opening hangs; two callers get one answer; a caller during the launch gets the launch's answer;
  `onOpened` before and after.
- `UnfinishedWipeLaunchTest`, `DatabaseClosedLaunchTest`, `WipeStepsTest` (a kill after each step): the same cases over the new launch.
- `MeshSystemStart`: an answer that never comes ends in a refusal within the time limit, and the service stops.
- `AppRoot`: a link, a quick action, restored state and a save before the answer.
- In the apps: a cold start with a saved chat open, a link into a closed app, a turn during the splash, a resumed wipe, a start by the system over a
  database that does not open, and the same on the iPhone Duo. Best with a build that holds the opening back for some seconds.

## Other owners

- Lead: architecture §7.5 (the order of a launch) and ADR-039.
- Core: nothing. `openDatabase` suspends already; its reads must not need the main thread.
