# ADR-059: The iPhone in the background: two CoreBluetooth modes, restoration identifiers, links that stay

Status: Draft 2026-12-22. Steps 1 to 5 are written (4 and 5 on 2026-12-30, which corrected decisions 2, 4 and 6). Nothing
here was measured on a phone: step 6 decides whether it works.

## Context
Before step 5 the app had no `UIBackgroundModes`, so iOS suspended it shortly after it left the screen: links went
silent, messages waited in the other phone's Outbox, and no notification could be shown (ADR-058). `appleBleRadio()` made
`AppleEngine()` and `createBlueFalconPeripheral()` without restoration identifiers.

### What iOS allows
| Situation | What happens | Source |
|---|---|---|
| In the background with the modes `bluetooth-central` and `bluetooth-peripheral` | The system wakes the app for Bluetooth events; about 10 s to handle each | [Core Bluetooth background guide][guide] |
| Scan in the background | Only with a service UUID filter; one report per device, longer intervals | same |
| Advertise in the background | No local name, less often; the UUID moves to an area that only iOS devices scanning for that UUID can read. Best effort: it slows down and may stop | same, [Apple engineer, forum 837516][ads] |
| The system removed the app from memory, or it crashed | Relaunched for a Bluetooth event it was waiting for (scan, pending connect, subscribed notification, advertising), when the managers had a restoration identifier | [TN3115][tn], [forum 836150][pending] |
| The person swiped the app away | **Not relaunched.** Since iOS 26 only apps that use AccessorySetupKit are | [TN3115][tn], [forum 806013][ask] |
| Bluetooth turned off in Settings | Not relaunched | [TN3115][tn] |
| Bluetooth button in Control Center | As for a swipe: since iOS 26 only AccessorySetupKit apps come back | [TN3115][tn], [forum 806013][ask] |
| The phone restarted | Relaunched, but only after the first unlock | [TN3115][tn] |

[guide]: https://developer.apple.com/library/archive/documentation/NetworkingInternetWeb/Conceptual/CoreBluetooth_concepts/CoreBluetoothBackgroundProcessingForIOSApps/PerformingTasksWhileYourAppIsInTheBackground.html
[ads]: https://developer.apple.com/forums/thread/837516
[tn]: https://developer.apple.com/documentation/technotes/tn3115-bluetooth-state-restoration-app-relaunch-rules
[pending]: https://developer.apple.com/forums/thread/836150
[ask]: https://developer.apple.com/forums/thread/806013

### What that means for pairs of phones
| Pair | Expected | Why |
|---|---|---|
| iPhone in the background, Android | Finds and connects | The Android service advertises our UUID in the open; the iPhone's filtered scan sees it. The iPhone must be the central: Android sees a background iPhone's advertisement only as Apple manufacturer data ([D. Young][overflow]) |
| iPhone in the background, iPhone on screen | Finds, slowly | The one on screen scans for the UUID, which reads the hidden area |
| Two iPhones in the background, already linked | The link can live on | Each frame wakes the other app |
| Two iPhones in the background, not linked | **Do not count on it** | Measured by others: only while the receiver's screen is lit and the app also ranges beacons ([D. Young][overflow]); [Herald][herald] needs location permission for it |

[overflow]: https://davidgyoungtech.com/2020/05/07/hacking-the-overflow-area
[herald]: https://heraldprox.io/design/protocol

### What the code does today
- Blue Falcon 3.8.2 can restore the scan (`AppleEngineConfiguration(restorationIdentifier)`, ADR-003) and the
  peripheral manager. It does not restore connections: links are built again.
- The writer's keepalive is a `delay`. It does not run in a suspended app, and the neighbor hangs up after 45 s of
  silence (ADR-031). PR 38 answers any frame with a keepalive when nothing was written for 10 s. It was written for a
  dozing Android, and it is what a suspended iPhone needs too: the neighbor's frame wakes it, and it answers.
- Before the first unlock after a restart iOS keeps the keys and the database closed (ADR-007). Since step 1 (2026-12-23)
  the whole app waits then: `UnlockGate` makes no `AppRoot`, so nothing reads the keys, opens the database or resumes a
  wipe, and what the system hands over (saved state, a link) is kept for after the unlock. This replaces the
  `ProtectedDataUnavailable` answer of the database factory in ADR-007. "Locked" is asked of the file itself: iOS
  refuses it (EPERM) or it is missing, **and** protected data is not available. `isProtectedDataAvailable` alone is also
  false on a phone that is locked after its first unlock, where the background has to work. Any other error stays the
  error it was. Nothing is ever deleted or made again because of a lock.
- If the keys are refused later, `RuntimeMode.Locked` and `IdentityState.Locked` are left at the next unlock. By TN3115
  iOS does not relaunch us before the first unlock, so all this is a safety net and not the usual path.
- Since step 2 (2026-12-23) the database and its folder are excluded from backups (ADR-007).
- A wipe makes a new radio generation in the same process, but the platform radio is one for the process
  (`RadioSwitch`): there is one central manager from the launch to the end. Only the GATT server is stopped and started.
- Since step 3 (2026-12-23) the app asks iOS for time (`beginBackgroundTask`) when it leaves the screen while something
  of ours is on its way to a peer we can reach (`DeliveryProgress`), and also when that starts just after. It gives the
  time back at the last ack, on return to the screen, when a wipe starts and when the system says so; after the last
  one it does not ask again until the app was on screen. What waits for a peer out of reach asks for nothing.
  Before step 5 this helps mostly on links where the iPhone is the central: without `bluetooth-peripheral` iOS
  answers a central's writes to an app in the background with an error ([guide][guide], "Foreground-Only Apps"), so an
  ack on such a link cannot come in, and the message goes again when the app is back.
- Since step 4 (2026-12-30) `AppRoot` owns the `PowerProfiles` of the process and tells them where the app is, from the
  same "in front" as the notifications. iOS takes no scan power, so a change of the profile means one fresh scan and
  nothing else. That scan is worth having: in front a device may be reported many times, in the background once per
  scan. Unlike on Android an ordinary launch reports the background too until its scene comes, because at launch iOS
  does not tell the two apart; it costs at most one more fresh scan.
- Since step 5 (2026-12-30) the launch makes the radio before the database is open (`RadioSwitch.prepare`), if Bluetooth
  is allowed and the phone was unlocked once. The mesh takes it over when it starts: when there is an identity and it
  may run in the background ([ADR-054](054-android-background-restart.md), `backgroundMesh`). What the graph did not ask
  for within 8 s is switched off, so a launch by iOS with no identity, no open database or the mesh off leaves nothing on
  the air.

## Options
| Option | Verdict |
|---|---|
| **A. Both CoreBluetooth modes, restoration identifiers, links kept alive** | Chosen: the only way for a radio app without a server |
| B. `BGTaskScheduler` (what the KMP schedulers wrap) | Rejected: runs now and then, when the system likes. Not a radio (ADR-058) |
| C. Push notifications to wake the app | Rejected: needs a server and the internet |
| D. Location permission and beacon ranging, for two background iPhones | Rejected for now: a messenger that says it does not track people would ask for the location all the time. Open again only if the measurement in step 6 is bad and Ruslan wants it |
| E. AccessorySetupKit, to come back after a swipe | Rejected: each accessory is picked by hand in a system sheet; strangers in a mesh are not accessories. Inferred from its purpose, not tried |
| F. Playing silence, or another mode we do not need | Rejected: against App Review guideline 2.5.4 (background modes only for their purpose), and it drains the battery |

## Decision (proposed)
1. `Info.plist` declares `bluetooth-central` and `bluetooth-peripheral`. An identifier without its mode makes
   CoreBluetooth throw, so the modes and the identifiers land in one commit.
2. One restoration identifier for the central manager and one for the peripheral manager, fixed strings. The managers
   are made during `didFinishLaunching`, before any screen: iOS hands over the restored state only to managers with the
   same identifiers made at launch ([forum 821008][early]). `AppDelegate` starts the graph there too, but the graph
   opens the database first, so the radio does not wait for it.
   The central manager is made at every launch and scans nothing by itself. Making the peripheral manager starts
   the server and its advertisement, so the launch makes it only when iOS names our identifier in
   `launchOptions[.bluetoothPeripherals]`. Without the key it comes with the mesh, a little later. Whether iOS sets the
   key for an app with scenes is to be seen on a phone.
3. No manager before Bluetooth is allowed: making one shows the system's question (ADR-056 asks at onboarding).
4. A restored scan counts as a running scan: it goes on until the mesh asks for one, and exactly one fresh scan then
   takes its place. Leaving it alone would be wrong: in the background iOS reports a device once per scan, so the
   neighbors it had reported to the app that is gone would stay silent. A restored scan that nobody asks for is stopped,
   and the stop waits until the manager is on, because iOS ignores it before.
   Restored links are not adopted but built again. As the central there is nothing to hang up: Blue Falcon connects
   with managers that have no identifier, so iOS never hands those connections back. As the peripheral iOS has no way to
   hang up: a central that is still subscribed becomes a new link with a new LINK_HELLO, and the neighbor opens its side
   again (ADR-031).
5. The iPhone in the background keeps the links it has and adds new ones as central. It never drops a healthy link
   because the app left the screen.
6. After a wipe the managers of the old generation are gone before the new ones are made: two managers with one
   identifier in a process are undefined. The central manager is never made twice (above). Blue Falcon makes a new
   peripheral manager at every start of the server and lets go of the old one at the stop, not only in a wipe but also
   after Bluetooth was off. The old one then lives until Kotlin's garbage collector runs, so the stop runs it
   (`OneServerAtATime`). A second identifier was the other way: the next launch would have to know which of the two iOS
   kept.
7. Text for people stays honest: "Delivery is slower when the app is not open", and nothing arrives after a swipe.

[early]: https://developer.apple.com/forums/thread/821008

### Amendment of 2027-01-01: a server without its identifier

Decision 6 does not hold on a phone. On an iPhone 16 Pro the second start of the server in a process was refused
("unsupported"), after a wipe and after Bluetooth off and on alike, although the stop had run the collector. The iPhone
then only scanned until the next launch.

- A start that fails under the identifier is tried again at once without it. Any failure counts, not only this refusal:
  to be visible now is worth more than to be handed back later. The next start tries the identifier first again.
- Until then iOS does not hand back the server of an app that it removed from memory. It still hands back the scan.
- The launch key of decision 2 stays right: only a server with the identifier can be named there.
- Open: what holds the earlier manager. One manager for the life of the process would make this fallback needless.

## Steps
Each step is a PR of its own. "Now" means it touches no file of PR 38 (`BlueFalconRadio`, `DefaultLinkManager`,
`BootClock`, their tests, `docs/areas/radio.md`).

| # | Step | When | Test |
|---|---|---|---|
| 1 | The runtime leaves `Locked`: `start()` is allowed from it, and iOS calls it on `protectedDataDidBecomeAvailable`; a database that is locked is a state, not a crash | **Now** | Host: Unavailable, then Present → Foreground; the DB is not opened while locked |
| 2 | The database and its folder are excluded from backups (ADR-007) | **Now** | Native test on the simulator reads the flag back |
| 3 | A `beginBackgroundTask` when the app leaves the screen while messages wait for an ack; it ends with the last ack or when the system says so | **Now** | Host test of the common part with a fake; the rest on a phone |
| 4 | iOS reports foreground and background to `PowerProfiles`, as `RadioStateReporter` does on Android | After 38, done 2026-12-30 | Host |
| 5 | Modes, identifiers, managers at launch, restored scan, the wipe rule above | After 38, done 2026-12-30 | Fake radio: one fresh scan replaces a restored one; a wipe leaves one manager |
| 6 | Measurement on phones (below), then keepalive and scan windows are tuned | After 5 | Phones |
| 7 | "Works only while the app runs" goes from the notification settings on iOS | After 6 passes | Screens |

## To check on phones (step 6)
1. iPhone locked for 30 min next to an Android phone, linked before: a message arrives and shows a notification; time it.
2. The same with the link made only after the lock.
3. Two iPhones locked, linked before: does the link live for 30 min, 2 h, a night?
4. Two iPhones locked, never linked: how long until they find each other, if at all; with a lit screen too.
5. The app removed from memory by the system (a debugger kill, not a swipe): a message from Android brings it back.
6. Restart, first unlock, app not opened: a message arrives.
7. Swipe, then Bluetooth off and on in Settings and in Control Center: nothing arrives until the app is opened, and the
   Outbox of the other phone delivers after it.
8. Battery per hour in the background against the budget of §8.6.
9. A wipe, then the background again: the old identity never comes back.

## Consequences
- An Android phone nearby makes iPhones reachable; a room of locked iPhones that never met does not work, and the app
  must not promise it.
- App Review asks what the two modes are for: the reason goes into the review notes.
- The launch makes the central manager also when the mesh will not run. With Bluetooth off iOS may then ask to turn it on,
  as it does whenever the mesh starts.
- ADR-054 promises iOS the switch "Work in the background". It is still hidden there (`BackgroundWork.chosenByUser`),
  because it had nothing to switch off before step 5. It can be shown once step 6 passes.
- Notifications need no change: the notifier runs whenever the process does (ADR-058).

## Open questions for Ruslan
- Is the location permission really out (option D), if two locked iPhones do not find each other in step 6?
