# 14. Device results

Measured numbers from real phones, one section per run. Each section names the date, the devices, the build
and the distance between the phones (with anything between them). The M1 run on 2026-11-27 did not record the
distance. The scripts are `scripts/device-test/dt.sh` (drives both phones) and `scripts/device-test/report.py`
(counts from the two pulled databases).

## M1: 2026-11-27

| | |
|---|---|
| Android | Pixel 6a, Android 17 (SDK 37, build CP4A.261105.040.A1) |
| iOS | iPhone 16 Pro, iOS 27.2.1 (24B156) |
| Pairing | none (the phones were never bonded) |
| Placement | same room, both apps in the foreground; distance not recorded |
| Build | debug, raw mode (ADR-027), Blue Falcon 3.8.0; commits up to "Transport: look up GATT characteristics at use" |
| Burst | `bitmessage://debug/burst`: N texts "<tag> i/N", each committed like a typed one; interval 0 or 100 ms |

**Counted as:** *delivered* = sender rows with status `DELIVERED`; *duplicated* = receiver texts stored more
than once; *lost* = texts with no receiver row. Burst time and latency (commit → `DELIVERY_ACK`) use the
sender's clock only. Receive times are on the receiver's clock, which differed from the Mac's by up to about
1 s. Events (kill, Bluetooth) are timed on the Mac when the command returned. All times are from the start
of the burst command (t0).

### Burst, both directions

| Run | Direction | Sent | Delivered | Duplicated | Lost | All acked in | Latency p50 / p95 / max |
|---|---|---|---|---|---|---|---|
| A1 | Android → iPhone | 100 | 100 | 0 | 0 | 2.1 s | 1001 / 1585 / 1831 ms |
| I1 | iPhone → Android | 100 | 100 | 0 | 0 | 2.0 s | 1073 / 1606 / 1851 ms |
| K1 | Android → iPhone | 100 | 100 | 0 | 0 | 2.3 s | 1175 / 1799 / 2064 ms |

K1 was meant as a kill test, but the kill landed 16 s after the burst started, after all 100 were acked, so
it counts as a third plain burst. A burst sustains about 45-50 messages/s.

### Receiving app killed during a send (interval 100 ms)

| Run | Direction | Kill / relaunch | Stored before the kill | Stored after relaunch | First after relaunch | Last stored | Delivered / duplicated / lost |
|---|---|---|---|---|---|---|---|
| K2 | Android → iPhone (iPhone killed) | +7.3 s / +15.8 s | 61 | 39 | 21.5 s | +38.8 s | 100 / 0 / 0 |
| K3 | iPhone → Android (Android killed) | +20.6 s / +26.1 s | 25 | 67 | 4.5 s | +53.0 s | 100 / 0 / 0 |

- After relaunch the receiver's counters show `duplicateMessagesReceived = 0` (K2: 39 received; K3: 67
  received). Every message arrived once.
- K3: the iOS deep-link launch took 17 s, so the send started at about +17 s and the kill came about 3.5 s
  into it. 25 + 67 = 92: 8 rows carry receive times inside the kill window because of the clock offset above.
- The tail is the ack timeout. A message written to the link just before the kill stays `Sent` until the
  30 s ack timeout (`Sent → Queued`, 04-state-machines.md) and is then sent again.

### Bluetooth off and on during a send (Android radio, interval 100 ms)

| Run | Direction | Bluetooth off / on | Before off | First after on | Last | Delivered / duplicated / lost |
|---|---|---|---|---|---|---|
| B1 | Android → iPhone | +3.5 s / +13.8 s | 19 acked | ack 16.2 s after on | ack +47.5 s | 100 / 0 / 0 |
| B2 | iPhone → Android | +16.8 s / +27.2 s | 27 received | received 3.2 s after on | received +48.0 s | 100 / 0 / 0 |

The link came back by itself both times. Only the Android radio was toggled: `adb shell cmd
bluetooth_manager` works without the user, and iOS has no command for it.

### End state

After all runs, both phones held the same 721 messages: 7 × 100 bursts plus 21 texts typed by hand in the
chat screen in both directions (Cyrillic and emoji included). Neither database had a duplicate
`message_id`, and `pending_ack` was empty on both.

### Found by these runs

- Android central setup failed at the first try (`subscription failed: Characteristic … is not part of the
  active GATT`). Blue Falcon's Android engine matches a characteristic by native identity, and a
  rediscovery (the iPhone's GATT database changed) replaces the native objects in place. Fixed in
  `BlueFalconRadio`: TX and RX are looked up from the peripheral's current services at each use, and the
  subscription is retried, the last time after a fresh discovery. No Blue Falcon change.
- Android uses a rollback journal, not WAL: `dt.sh pull` copies only database files that exist.

## M2: 2026-12-01 and 2026-12-02

| | |
|---|---|
| Android | Pixel 6a, Android 17 (SDK 37) |
| iOS | iPhone 16 Pro, iOS 27.2.1 |
| Pairing | none |
| Placement | same room, both apps in the foreground; **distance: not yet given by the developer** |
| Build | debug, Noise XX sessions (ADR-029), hop ack with epoch (ADR-028 amendment), Blue Falcon 3.8.0. D9, K8, B7 and D10 at `acff8e2`; K9, B8 and B9 at `692e30a` |
| Burst | `bitmessage://debug/burst`, 100 texts, 100 ms apart; disruption about 3 s after the burst starts |

**Counted as** in M1 (`report.py`). **Phases** come from the sender's Recovery Timeline (Diagnostics): for
runs where the Pixel sends, from the `Mark` the script sets just before the disruption; where the iPhone sends,
from the iPhone's `LinkDown`. *Link* = a Ready link again, *Session* = the Noise handshake done, *Resend* = the
first message sent again. Kill and Bluetooth times are on the Mac, from `Mark`.

### Recovery runs on the final code

| Run | Disruption | Sender | Disruption ends | Link | Session | Resend | Last ack | Delivered / duplicated / lost |
|---|---|---|---|---|---|---|---|---|
| D9 | Pixel drops the link | Pixel | at once | +4.7 s | +4.9 s | +4.9 s | 5.0 s max latency | 100 / 0 / 0 |
| D10 | Pixel drops the link | iPhone | at once | n/a | n/a | n/a | 3.8 s max latency | 100 / 0 / 0 |
| K8 | iPhone app killed (+2.8 s) | Pixel | relaunched +10.6 s | +14.3 s | +14.6 s | +14.6 s | 12.3 s max latency | 100 / 0 / 0 |
| K9 | Pixel app killed | iPhone | relaunched +5.8 s | +4.9 s | +5.4 s | +5.4 s | 10.0 s max latency | 100 / 0 / 0 |
| B7 | Pixel Bluetooth off | Pixel | on +10.4 s | +23.5 s | +23.8 s | +23.9 s | 23.9 s max latency | 100 / 0 / 0 |
| B8 | Pixel Bluetooth off | iPhone | on +10.7 s | +12.7 s | +13.0 s | +13.0 s | 13.3 s max latency | 100 / 0 / 0 |
| B9 | Pixel Bluetooth off | Pixel | on +10.7 s | +13.2 s | +13.4 s | +13.5 s | 13.8 s max latency | 100 / 0 / 0 |

The iPhone timeline of D10 was not read (the run was stopped while the counters were copied); its latencies bound
the recovery. K9's phases start at the iPhone's `LinkDown`, which came after the kill, so they are shorter
than the relaunch time from the Mac.

**Every run recovers in less than 30 s** from the start of the disruption, and in 2-5 s from its end. The
slowest phase is always getting a link back: the handshake takes 0.2-0.5 s after the link is Ready and the
first resend follows within 50 ms. For a kill, the relaunch itself is most of it (K8: 8 s from kill to
relaunch, then 4 s to the link). B7 lost 13 s after Bluetooth came on: the Pixel connected first to the
iPhone's old private address, still in Blue Falcon's peripheral set, and waited for the 10 s connect timeout.
`692e30a` counts only new devices and RSSI updates as sightings; B8 and B9 on that build got the link back
2.0-2.5 s after Bluetooth on.

### Found by these runs (all fixed)

- **iOS keeps a stale peripheral link** (no disconnect callback on the peripheral side): a reconnecting
  Android central had two links and the old one won, 45 s to recover. The newer link from the same central now
  wins (`dfe6f39`).
- **No LINK_HELLO after a reconnect** on the iPhone (the session is reused, the subscription state lags): an
  unsubscribe ends the link (`9885d1e`), a new LINK_HELLO on a Ready link opens a new link (`1e15517`), and any
  write from a central reports its link (`acff8e2`).
- **A message waited 30 s for its end-to-end ack** because a DELIVERY_ACK was lost with the link: owed acks
  are sent again on every new session and deleted only once hop-acked (`c000a14`).
- **Android stopped seeing the peer after 30 min of scanning**: an unfiltered scan is moved to opportunistic
  mode (`regularScanTimeout`). The scan restarts every 25 min (`0338be7`).
- **No reconnect after Bluetooth on** (B5): the scan loop was still running and the restart was skipped; a
  start now always cancels and restarts it (`acff8e2`).
- **Stale private address after Bluetooth on** (B7): see above (`692e30a`).
- Earlier passes (D5-D8, K4-K7, B3-B6) ran on builds before these fixes; D6 and B5 did not recover and are
  the runs that found the last two scan bugs. Their numbers are not kept as results.

### Notes

- `devicectl` is slow: a launch by deep link takes 10-20 s and copying the iPhone's files 30-60 s, so iPhone
  timings come from its own timeline, never from the Mac.
- The iPhone must stay unlocked with the app in the foreground: M2 has no background mode.
- Only the Android radio was toggled by script; the manual iPhone Bluetooth run below is still to be done.

## Manual run: iPhone Bluetooth off and on during a send

iOS has no command to turn Bluetooth off, so this run is done by hand. It mirrors B1 and B2 above with the
iPhone's radio. Use the debug build of the milestone under test on both phones, both apps in the foreground.

1. Note the date, the build (commit), both OS versions and the **distance between the phones**.
2. On the Mac: `export ANDROID_SERIAL=<serial> IOS_UDID=<udid>`. Open the chat on both phones and check that the
   header shows "Nearby".
3. **iPhone sends.** Start the burst and a stopwatch at the same moment:
   `scripts/device-test/dt.sh burst i 100 M1 100` (100 texts, 100 ms apart; the launch takes 10-20 s before
   the first text, so start the stopwatch when the first "M1 1/100" appears on the Pixel).
4. About 3 s after the first text, turn Bluetooth off in **Settings > Bluetooth** on the iPhone. Control Center
   only disconnects accessories and leaves the radio on, so it does not test this. Write down the stopwatch time.
5. After 10 s, turn Bluetooth on again in Settings > Bluetooth and go back to the app. Write down the time.
6. Note when the Pixel shows the first new message after Bluetooth came back, and when "M1 100/100" arrives.
7. **Android sends.** Repeat steps 3-6 with `scripts/device-test/dt.sh burst a 100 M2 100`, again turning off
   the iPhone's Bluetooth; watch the iPhone's chat for the messages and the Pixel's bubbles for Sent and
   Delivered.
8. Wait until the sender shows Delivered on the last message (or 5 min), then copy the databases and count:
   `scripts/device-test/dt.sh pull <dir>` and
   `scripts/device-test/report.py <dir> M1 100 i` / `scripts/device-test/report.py <dir> M2 100 a`.
9. Add a section here: delivered / duplicated / lost for each direction, the off and on times, the time to
   the first message after Bluetooth came back, the time of the last message, and the distance.
10. Clean up: `scripts/device-test/dt.sh uninstall`, and check that Bluetooth is on on both phones.

## M2 final matrix: 2026-12-08 (V1, superseded)

**Superseded by V2 at `9fc76c1` (below).** Kept for history: the fixes R2, A1 and R3 came out of these runs.

| | |
|---|---|
| Android | Pixel 6a, Android 17 (SDK 37) |
| iOS | iPhone 16 Pro, iOS 27.2.1 |
| Pairing | none |
| Placement | same room, both apps in the foreground, **distance about 3 m** (given by Ruslan), nothing between the phones |
| Build | debug at **`6c6fee7`** for every row (design port, Blue Falcon 3.8.1, P1 message 3 confirmation, P2 owed acks resent on link loss + link steps in the Timeline, per-reason ack counters). Installed once with `dt.sh install` |
| Burst | 100 texts, 100 ms apart (K2b, K7, K8: 250 ms, so the slow iPhone kill lands inside the burst); disruption about 3 s after the first text |
| Driver | `scripts/device-test/run.sh <tag> <D\|K\|B> <a\|i> "3 m"`; output in `build/device-test/runs/<tag>/` |

**Clocks.** No row mixes the phones' clocks. *Phases* come from one phone's Timeline: the Pixel's for every D and
B row and for K rows where the Pixel sends (from the `Mark` set right before the disruption), the iPhone's for K rows
where the iPhone sends (from its `LinkDown`; the Pixel's Timeline restarts with the killed app). *Max latency* is
the sender's send → `DELIVERED` time on its own clock. Mac times (from `events.txt`) are used only to say when a
kill or relaunch happened. Discovery follows the AdvertisementSeen rule (a sighting before the LinkDown counts as 0;
`n/a` = the recovery link has no AdvertisementSeen step, the peer was not newly sighted). *Hs* = handshakes after
the start; *dup-close* = the known M2 issue (SessionDown right after LinkReady and a second handshake).

### D: the Pixel drops its links (debug drop, a polite disconnect)

| Run | Sender | Dist. | Clock | LinkDown | Discovery | Connect | Hello | Link | Session | Hs | dup-close | Max latency | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| D1 | Pixel | 3 m | Pixel | +0.3 s | 0.0 s | 1.9 s | 0.0 s | +3.1 s | +8.5 s | 1 | no | 8.7 s | 100 / 0 / 0 |
| D2 | Pixel | 3 m | Pixel | +0.3 s | n/a | 2.3 s | 0.1 s | +3.6 s | +9.2 s | 1 | no | 9.3 s | 100 / 0 / 0 |
| D3 | Pixel | 3 m | Pixel | +0.4 s | 0 (seen before) | 3.8 s | 0.0 s | +5.2 s | +5.5 s | 1 | no | 5.4 s | 100 / 0 / 0 |
| D4 | iPhone | 3 m | Pixel | +0.4 s | 0.0 s | 2.1 s | 0.1 s | +3.7 s | +9.0 s | 1 | no | 8.9 s | 100 / 0 / 0 |
| D5 | iPhone | 3 m | Pixel | +0.2 s | n/a | 2.1 s | 0.1 s | +3.3 s | +8.8 s | 1 | no | 8.8 s | 100 / 0 / 0 |
| D6 | iPhone | 3 m | Pixel | +0.2 s | n/a (Pixel peripheral) | n/a | 0.1 s | +10.1 s | +10.5 s | 1 | no | 10.7 s | 100 / 0 / 0 |

D6 on the iPhone's clock (it noticed the drop here): discovery 2.1 s, connect 3.6 s, hello 0.0 s, Link +5.7 s,
Session +6.2 s from its LinkDown.

**5 s handshake wait in D1, D2, D4, D5** (every D run where the Pixel came back as central): the Pixel's link is
Ready 3-4 s after the drop, but its session comes 5.3-5.6 s later. The iPhone (peripheral) never sees the drop
(no LinkDown, no SessionDown in its Timeline) and records the new link only at that moment
(`LinkReady/Peripheral` with no `GattReady` step, at the same time as the Pixel's first handshake message).
The Pixel, the higher PeerId, starts the handshake only after `FALLBACK_MS` = 5 s. Recovery stays under 11 s.

### K: the receiving app is killed and relaunched

| Run | Sender (killed) | Dist. | Clock | LinkDown | Discovery | Connect | Hello | Link | Session | Hs | dup-close | Max latency | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| K1 | Pixel (iPhone) | 3 m | Pixel, from Mark | +6.5 s | n/a (Pixel peripheral) | n/a | 0.1 s | +21.1 s | +21.5 s | 1 | no | 15.5 s | 100 / 0 / 0 |
| K2 | Pixel (iPhone) | 3 m | Pixel | +9.2 s | — | — | — | — | — | — | — | 0.5 s | 100 / 0 / 0 |
| K2b | Pixel (iPhone) | 3 m | Pixel, from Mark | +10.6 s | 16.3 s | 2.3 s | 0.0 s | +30.2 s | +30.6 s | 1 | no | 25.2 s | 100 / 0 / 0 |
| **K3** | Pixel (iPhone) | 3 m | Pixel, from Mark | +4.4 s | n/a (Pixel peripheral) | n/a | 0.1 s | **+40.1 s** | **+40.5 s** | 1 | no | **36.6 s** | 100 / 0 / 0 |
| K7 | Pixel (iPhone) | 3 m | Pixel, from Mark | +4.6 s | 16.8 s | 2.2 s | 0.0 s | +24.6 s | +24.9 s | 1 | no | 21.5 s | 100 / 0 / 0 |
| K8 | Pixel (iPhone) | 3 m | Pixel, from Mark | +6.3 s | 16.5 s | 2.2 s | 0.0 s | +26.0 s | +26.2 s | 1 | no | 22.4 s | 100 / 0 / 0 |
| K4 | iPhone (Pixel) | 3 m | iPhone, from LinkDown | 0 | n/a (iPhone peripheral) | n/a | 0.1 s | +8.6 s | +9.0 s | 1 | no | 9.5 s | 100 / 0 / 0 |
| K5 | iPhone (Pixel) | 3 m | iPhone, from LinkDown | 0 | n/a | n/a | 0.1 s | +4.6 s | +5.2 s | 1 | no | 9.6 s | 100 / 0 / 0 |
| K6 | iPhone (Pixel) | 3 m | iPhone, from LinkDown | 0 | n/a | n/a | 0.1 s | +4.8 s | +5.3 s | 1 | no | 9.8 s | 100 / 0 / 0 |

- The iPhone kill and relaunch go through `devicectl`: on the Mac the kill came 4.3-6.3 s after the Mark and the
  relaunch returned 10.4-12.7 s after the kill. The Pixel's LinkDown is the kill seen by the Pixel (0-4 s after it).
  From the Pixel's LinkDown to its session: K1 15.0 s, K2b 20.0 s, **K3 36.1 s**, K7 20.3 s, K8 19.9 s.
- **K2 is not a kill test**: the kill landed after all 100 were acked (max latency 0.5 s). K2b repeats it with
  250 ms between texts. K7 and K8 are extra runs of the same scenario, made after K3 failed.
- **K3 fails the 30 s limit.** After the relaunch the iPhone (central) connected to the Pixel twice and reached
  GattReady (4.4 s and 13.9 s after app start) but neither link became Ready; the Pixel's GATT server saw both
  connections from the iPhone's old address and dropped them about 8 s later without a LINK_HELLO. The third link
  (25.3 s after app start, from a new address) worked. Pixel log: `build/device-test/runs/V1K3/logcat-a.txt`.
- In K2b, K7 and K8 the relaunched iPhone's own connect (ConnectStarted 0.1 s after start) never reached GattReady;
  the link came only when the Pixel connected to it 9-11 s after the app start. In K1 the iPhone's connect worked
  (Ready 3.8 s after start). So the relaunched iPhone got its own link in 1 of 5 runs.
- The relaunched Pixel (K4-K6) always connected at once: Ready 2.9-3.2 s after app start.

### B: the Pixel's Bluetooth off for 10 s

| Run | Sender | Dist. | Clock | LinkDown | Discovery | Connect | Hello | Link | Session | Hs | dup-close | Max latency | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| B1 | Pixel | 3 m | Pixel | +0.4 s | 10.5 s | 2.0 s | 0.0 s | +12.9 s | +13.2 s | 1 | no | 13.2 s | 100 / 0 / 0 |
| B2 | Pixel | 3 m | Pixel | +0.3 s | 10.8 s | 2.0 s | 0.0 s | +13.2 s | +13.4 s | 1 | no | 13.6 s | 100 / 0 / 0 |
| B3 | Pixel | 3 m | Pixel | +0.7 s | 10.4 s | 2.1 s | 0.0 s | +14.1 s | +14.4 s | 1 | no | 14.0 s | 100 / 0 / 0 |
| B4 | iPhone | 3 m | Pixel | +0.4 s | 17.6 s | 2.0 s | 0.1 s | +21.1 s | +21.3 s | 1 | no | 21.2 s | 100 / 0 / 0 |
| B5 | iPhone | 3 m | Pixel | +0.7 s | 10.3 s | 2.0 s | 0.0 s | +13.0 s | +13.3 s | 1 | no | 13.0 s | 100 / 0 / 0 |
| B6 | iPhone | 3 m | iPhone, from LinkDown | 0 | n/a | n/a | 0.1 s | +13.5 s | +13.9 s | 2 | crash | 15.7 s | 100 / 0 / 0 |
| B6b | iPhone | 3 m | Pixel | +0.3 s | 10.4 s | 2.0 s | 0.0 s | +12.8 s | +13.1 s | 1 | no | 13.2 s | 100 / 0 / 0 |

- Bluetooth came on at about +10.4 s; the Pixel sees the iPhone at once after that and has a session 2.5-4 s later.
- **B4**: the Pixel's first link after Bluetooth on (central, GattReady at +12.9 s) never became Ready on the Pixel,
  while the iPhone recorded it as Ready; the Pixel connected again 5 s later. 8 s lost, still under 30 s.
- **B6: the Pixel app crashed** 10 s after Bluetooth on, at 15:17:05, from a back gesture on the Pixel while a
  pop-up was closing: `IllegalStateException: This input is not added to any dispatcher` in
  `androidx.navigationevent.NavigationEventInput.dispatchOnBackProgressed` (trace:
  `build/device-test/runs/V1B6/crash-a.txt`). The app was opened again from the launcher. The iPhone kept all 100,
  every one once, but the run had a second disruption; B6b repeats it cleanly.

### Counters (all runs)

- `acksNotSentBackpressure` = 0 and `acksNotSentNoRoute` = 0 on both phones in every run. `acksNotSentNoSession`
  rose by 0-2 per run on the receiver, after link losses, as expected.
- `inbox.acksResentOnLinkDrop` rose by 1 on the receiver in most D runs and in B1, B3, B4, B6b (0 in K runs: the receiver's
  process was restarted, so its counters start again at 0).
- `duplicateMessagesReceived` was 1-2 per process on the receivers; no text was stored twice (duplicated = 0
  everywhere) and none was lost.
- The known duplicate-link close (SessionDown right after LinkReady, second handshake) did not happen on any
  recovery link of the matrix. B6's second handshake is the crash. At the first contact after the install (before
  D1) the Pixel had two links (L1 central, L2 peripheral); 4.7 s after the first session the link and the session
  went down and a third link and a second handshake followed (session again 8.0 s after the first one).

### Tools checked on the real phones

- `dt.sh stats a` joined the chunked logcat stats of its own request id (3 chunks, 2.3 KB) and the newest Timeline
  entries after the Mark were present in every run.
- `report.py phases` read the P2 Timeline (link steps with role and link id) in every run; it now also prints the
  number of handshakes and SessionDowns after the recovery LinkReady.

### Manual runs (need Ruslan)

| Run | Scenario | Status |
|---|---|---|
| R1-R5 | iPhone Bluetooth (both senders), metal box, no-grant install, Pixel restart | not run on `6c6fee7`: the build was replaced (V2) before Ruslan ran them |

## M2 final matrix: 2026-12-08 (V2)

| | |
|---|---|
| Android | Pixel 6a, Android 17 (SDK 37) |
| iOS | iPhone 16 Pro, iOS 27.2.1 |
| Pairing | none |
| Placement | same room, both apps in the foreground, **distance about 3 m**, nothing between the phones |
| Build | debug at **`9fc76c1`** for every row: V1's build plus R2 (`3a2ffc0`, relaunch recovery), A1 (`b8f18bc`, navigationevent 1.2.0) and R3 (`9fc76c1`, early notifications held until CentralReady, 1 s wait for an Unsupported notify, iOS entry kept when disconnect is refused). Installed once with `dt.sh install` |
| Burst | 100 texts, 100 ms apart (K with the iPhone killed: 250 ms); disruption about 3 s into the burst |
| Driver | `scripts/device-test/run.sh`; per run `build/device-test/runs/V2<run>/` with **`logcat-a.txt`** (Pixel: `BleRadio`, `LinkManager`, `BluetoothGattServer`, `AndroidRuntime`, `DebugTools`) |

Clocks, columns and the AdvertisementSeen rule as in V1. Every run section here: distance about 3 m.

### D: the Pixel drops its links

| Run | Sender | Dist. | Clock | LinkDown | Discovery | Connect | Hello | Link | Session | Hs | Max latency | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| D1 | Pixel | 3 m | Pixel | +0.4 s | 0.0 s | 2.0 s | 0.0 s | +3.7 s | +9.0 s | 1 | 9.0 s | 100 / 0 / 0 |
| D2 | Pixel | 3 m | Pixel | +0.2 s | 0.0 s | 2.4 s | 0.1 s | +3.5 s | +9.0 s | 1 | 9.2 s | 100 / 0 / 0 |
| D3 | Pixel | 3 m | Pixel | +0.3 s | 0 (seen before) | 2.3 s | 0.1 s | +3.6 s | +8.9 s | 1 | 8.9 s | 100 / 0 / 0 |
| D4 | iPhone | 3 m | Pixel | +0.4 s | 0.0 s | 2.3 s | 0.1 s | +3.8 s | +9.2 s | 1 | 9.1 s | 100 / 0 / 0 |
| D5 | iPhone | 3 m | Pixel | +0.4 s | n/a (Pixel peripheral) | n/a | 0.1 s | +14.1 s | +14.4 s | 1 | 14.5 s | 100 / 0 / 0 |
| **D6** | iPhone | 3 m | Pixel | +0.5 s | n/a (Pixel peripheral) | n/a | 0.1 s | **+105.4 s** | **+105.7 s** | 1 | **105.9 s** | 100 / 0 / 0 |
| D7 (extra) | iPhone | 3 m | Pixel | +0.2 s | 0 (seen before) | 2.7 s | 0.0 s | +3.9 s | +9.3 s | 1 | 9.4 s | 100 / 0 / 0 |
| D8 (extra) | iPhone | 3 m | Pixel | +0.3 s | 0.0 s | 1.9 s | 0.1 s | +3.4 s | +9.1 s | 1 | 9.0 s | 100 / 0 / 0 |
| D9 (extra) | iPhone | 3 m | Pixel | +0.3 s | 0.0 s | 2.0 s | 0.1 s | +3.6 s | +9.1 s | 1 | 9.0 s | 100 / 0 / 0 |

- **The 5 s fallback (known issue)** is in every D run where the Pixel came back as central (D1-D4, D7-D9): link
  Ready at +3.4-3.9 s, session 5.3-5.5 s later.
- **D6 fails (105 s).** The Pixel was the peripheral (the iPhone central). The drop called `cancelConnection` on the
  Pixel's GATT server, but the connection stayed up: the Pixel saw no `onConnectionState(connected=false)` for 102 s.
  The iPhone did not see a drop either, and every 5-6 s it recorded a new `LinkReady/Central` (L21-L34, each a
  LinkDown + LinkUp of the old entry). The Pixel saw only `GattReady/Peripheral` for each (L7-L21), never
  LinkReady, and its link state machine hung up 5 s later (`LinkManager: disconnect (link state machine)` →
  `cancelConnection`, 15 times, with no effect). The iPhone kept sending into these links (`hopAckTimeouts` 24,
  `requeuedOnLinkDrop` +225). 84 s after its LinkDown the iPhone ended its session, the connection really closed
  (20:13:56) and a fresh link was Ready 2 s later (iPhone session +100.1 s). Files: `build/device-test/runs/V2D6/` (logcat-a.txt,
  stats-a.txt, stats-i.txt; the iPhone's 300-entry Timeline lost its Mark to the Resend entries).
- D5 is the same start (Pixel peripheral) but its connection did close 7 s after the drop; 14 s in all.
- D7-D9 were run to see how often D6 happens. In all three the Pixel was the central, so the D6 case did not come
  up again; four iPhone drops (`dt.sh drop i`) did not make the Pixel the peripheral either.

### K: the receiving app killed and relaunched

| Run | Sender (killed) | Dist. | Clock | LinkDown | Link | Session | Hs | Max latency | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|---|
| K1 | Pixel (iPhone) | 3 m | Pixel, from Mark | +15.1 s | +39.2 s | +39.6 s | 1 | 24.8 s | 100 / 0 / 0 |
| K2 | Pixel (iPhone) | 3 m | Pixel, from Mark | +17.8 s | +40.2 s | +40.6 s | 1 | 23.1 s | 100 / 0 / 0 |
| K3 | Pixel (iPhone) | 3 m | Pixel, from Mark | +7.4 s | +23.7 s | +24.0 s | 1 | 17.0 s | 100 / 0 / 0 |
| K4 | iPhone (Pixel) | 3 m | iPhone, from LinkDown | 0 | +8.8 s | +9.2 s | 1 | 9.7 s | 100 / 0 / 0 |
| K5 | iPhone (Pixel) | 3 m | iPhone, from LinkDown | 0 | +4.8 s | +5.3 s (final +21.5 s) | 3 | 0.4 s | 100 / 0 / 0 |
| K5b (repeat) | iPhone (Pixel) | 3 m | iPhone, from LinkDown | 0 | +5.2 s | +5.6 s | 1 | 10.0 s | 100 / 0 / 0 |
| K6 | iPhone (Pixel) | 3 m | iPhone, from LinkDown | 0 | +5.5 s | +5.9 s (final +15.4 s) | 2 | 10.5 s | 100 / 0 / 0 |

iPhone killed (K1-K3), the numbers the radio engineer and the reviewer asked for:

| | K1 | K2 | K3 |
|---|---|---|---|
| Pixel LinkDown → SessionUp (Pixel clock) | 24.5 s | 22.8 s | 16.6 s |
| of which kill → relaunch command returned (Mac, `devicectl`) | 20.3 s | 18.5 s | 12.0 s |
| iPhone app start → LinkReady / SessionUp (iPhone clock) | 3.8 / 4.3 s | 3.7 / 4.1 s | 4.1 / 4.4 s |
| Recovery link | iPhone central (Pixel peripheral) | same | same |
| "notification lane stuck" / "restarting the GATT server" | 0 / 0 | 0 / 0 | 0 / 0 |
| "central setup failed: service missing" | 0 | 0 | 0 |
| "restart in … ms", "planned GATT server restart skipped", "notify unsupported, no subscription after 1000 ms" | 0 | 0 | 0 |
| other BleRadio warnings | none | none | `notify failed, hung up: IllegalStateException` at the kill (20:22:17.669, 6 ms after the disconnect) |
| linkUnexpectedEvents (Pixel / iPhone) | 0 / 0 | 0 / 0 | 0 / 0 |

- Pixel's LinkDown came at the kill (0-1 s on the Mac). The Pixel never connected as central to the dead app (no
  sighting while it was dead), so no service-missing attempt was needed. The relaunched iPhone connected as central
  in 3.7-4.1 s every time (V1: in 1 of 5), so the "Pixel central Ready under 13 s" case did not come up.
- K5's kill landed after the last text was received (the 20-text check was slow), so its latency says nothing; K5b
  repeats it. **K5 and K6 show the known duplicate-link close**: K5 three times in a row on the iPhone (session up,
  down 4.6 s later, again), final session 21.5 s after the LinkDown; K6 once (15.4 s); the relaunched Pixel had
  it at first contact in K5 (twice) and K6. In K5 the Pixel counted `linkUnexpectedEvents` = 2; every other run 0.

### B: the Pixel's Bluetooth off for 10 s

| Run | Sender | Dist. | Clock | LinkDown | Discovery | Connect | Hello | Link | Session | Hs | Max latency | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| B1 | Pixel | 3 m | Pixel | +0.4 s | 10.4 s | 2.0 s | 0.0 s | +12.8 s | +13.1 s | 1 | 13.1 s | 100 / 0 / 0 |
| B2 | Pixel | 3 m | Pixel | +0.5 s | 11.0 s | 2.0 s | 0.0 s | +13.6 s | +14.0 s | 1 | 13.9 s | 100 / 0 / 0 |
| B3 | Pixel | 3 m | Pixel | +0.4 s | 10.6 s | 2.0 s | 0.0 s | +13.0 s | +13.3 s | 1 | 13.3 s | 100 / 0 / 0 |
| B4 | iPhone | 3 m | Pixel | +0.3 s | 10.5 s | 2.0 s | 0.0 s | +12.8 s | +13.2 s | 1 | 13.3 s | 100 / 0 / 0 |
| B5 | iPhone | 3 m | Pixel | +0.9 s | 10.6 s | 2.0 s | 0.0 s | +13.5 s | +13.9 s | 1 | 13.3 s | 100 / 0 / 0 |
| B6 | iPhone | 3 m | Pixel | +0.3 s | 10.7 s | 2.0 s | 0.0 s | +13.0 s | +13.3 s | 1 | 13.4 s | 100 / 0 / 0 |

linkUnexpectedEvents 0 on both phones in every B run; no hello wait on the Pixel (hello 0.0 s, session 0.3-0.4 s
after the link); no BleRadio warning. The B4 one-sided hello of V1 did not come back.

### Counters

- `acksNotSentBackpressure` = 0 and `acksNotSentNoRoute` = 0 on both phones in every run; `acksNotSentNoSession`
  0-4 per process, after link losses.
- `inbox.acksResentOnLinkDrop` stayed at 1-4 per process.
- No text was stored twice or lost in any run; `duplicateMessagesReceived` 1-4 per process on the receivers.

### Manual runs and the A1 check

Driven by `scripts/device-test/manual.sh` (trigger texts "go0".."go5" typed on the iPhone); log
`build/device-test/runs/manual.log`, Pixel logcat `build/device-test/runs/manual-logcat-a.txt`.

| Run | Scenario | Status |
|---|---|---|
| A1 | back swipes over open More menus on the Pixel (crash check) | not run yet: waits for Ruslan |
| R1 | iPhone Bluetooth off/on, Pixel sends | not run yet: waits for Ruslan |
| R2 | iPhone Bluetooth off/on, iPhone sends | not run yet: waits for Ruslan |
| R3 | real range loss (iPhone in a metal box 20 s), Pixel sends | not run yet: waits for Ruslan |
| R4 | Pixel install without granted permissions, granted in the app's prompt | not run yet: waits for Ruslan |
| R5 | Pixel restart while the iPhone is peripheral | not run yet: waits for Ruslan |

Not run on the V2 build; run on `e449c55` in V3 block M (below).

## M2 rerun (V3): 2026-12-10, block 1 and block D

| | |
|---|---|
| Android | Pixel 6a |
| iOS | iPhone 16 Pro |
| Pairing | none |
| Placement | same room, both apps in the foreground, **distance about 3 m** (confirmed by Ruslan), nothing between the phones |
| Build | **debug at `e449c55`** for every row: R7 (a hang-up ends our side at once; Android's confirmation runs in the background) on Blue Falcon **3.8.2** (`6ed8a04`). Installed once with `dt.sh install`; not changed during the block |
| Plan | the M2 rerun plan, approved by Ruslan with his changes; blocks M, R and E follow |
| Driver | `scripts/device-test/run.sh`; per run `build/device-test/runs/V3<run>/` (not committed) with `logcat-a.txt`, `stats-a.txt`, `stats-i.txt`, `report.txt`, `events.txt`. R7 figures: `scripts/device-test/r7watch.py` |
| Screens | iPhone Auto-Lock Never (Ruslan). The Pixel's screen timeout (60 s) was left as it is; a wake key every 25 s kept it on (no setting changed); the keyguard never showed during the block |

Clocks: each figure comes from one phone's clock. Recovery: the Pixel's Timeline, from its Mark (F, D, C) or from
its LinkDown (K, B: the plan's pass rule). Latency (send to ack): the sender's database. iPhone start to LinkReady:
the iPhone's Timeline. Harness times: the Mac (`events.txt`).

Delivery stats (P3) in every row below, both phones: `noHopAckTimeoutsOpen/Max` 0/0, `noHopAckLinksEnded` 0,
`hopAckTimeoutsInARowOpen/Max` 0/0, `hopAckLatency1to5s`, `5to10s`, `Over10s` and `Unmeasured` 0. The column
"Hop-ack max" gives `hopAckLatencyMaxMs` (Pixel / iPhone). These counters count from each app's start, so a row
holds the value after that run (the iPhone restarts in every K run).

`linkUnexpectedEvents`: iPhone 0 in every row. Pixel 0 until F6, where it became 1 (the link churn, flag 3); it
never grew after that, so every later row reads 1 and adds 0.

### Block 1

| Check | Result |
|---|---|
| Distance | about 3 m (Ruslan) |
| Phone state | iPhone Auto-Lock Never; both phones unlocked; both apps in front |
| Lock icon, iPhone | shows (confirmed by Ruslan) |
| Lock icon, Pixel | shows: the chat header reads "Nearby · Bluetooth · lock" (screenshot in `build/device-test/runs/V3block1/`, not committed: it shows chat content) |

The first start was blocked: after the 15 min debug install the iPhone was locked and the Pixel dozed into its
keyguard (60 s timeout). Ruslan unlocked both; nothing was run before that.

### P: pre-checks

| Run | Scenario | Sender | Pixel role | Delivered / dup / lost | Latency p50 / p95 / max | Hop-ack max |
|---|---|---|---|---|---|---|
| P1a | 20 texts, 100 ms apart | Pixel | Central | 20 / 0 / 0 | 253 / 549 / 549 ms | 339 / 198 ms |
| P1i | 20 texts, 100 ms apart | iPhone | Peripheral | 20 / 0 / 0 | 280 / 429 / 429 ms | 339 / 257 ms |
| P2 | one text of exactly 4 096 bytes | Pixel | Peripheral | 1 / 0 / 0 (4 096 bytes stored on the iPhone) | 1 193 ms | - |
| P2 | one text of 4 097 bytes | Pixel | Peripheral | refused: not stored on either phone | - | - |

- P1a: `priority request HIGH call=ok` at the burst, `BALANCED call=ok` 6.8 s later (Pixel). call=ok means Blue
  Falcon's call returned, not that Android applied it.
- P1a: 20 s after the burst started, with no disruption, the iPhone completed a connect as central while the Pixel-central
  link was up; the Pixel closed the old link as `Duplicate` and kept the new one (Pixel peripheral). No text lost
  (flag 1).
- P2 was sent with the burst deep link (text `TPa0`, then `x` to 4 096 bytes, no spaces), not pasted by hand; the
  4 097-byte refusal shows only as DebugTools' "burst 1 not committed". See "Not run".
- To get the Pixel back to central for P2, `drop a` was sent 3 times; each time it came back as peripheral.
  Recoveries (Pixel Timeline, LinkDown to SessionUp): not taken for the first, **16.3 s** and **15.9 s** for the
  others. Informal observations, not matrix rows (flag 2).

### F: forced D6 (ADR-031 item 1)

`run.sh V3F<n> F i 3m`; the iPhone sends, the Pixel is the peripheral before arming in every attempt (no extra
drops needed). F1: 100 texts 100 ms apart; F2-F6: `INTERVAL=300` (a 30 s burst, so the drop falls inside it).
A run counts only if `report.py logs` says COUNTS.

| Run | Forced D6 | LinkDown | Link | Session | Hang-ups / not confirmed | Latency p50 / p95 / max | Hop-ack max | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|
| F1 | does not count (idle) | +0.3 s | +14.0 s | +14.3 s | 1 / 1 | 287 / 424 / 470 ms | 758 / 257 ms | 100 / 0 / 0 |
| F2 | does not count (idle) | +0.3 s | +0.4 s | +0.7 s | 1 / 1 | 399 / 479 / 848 ms | 758 / 257 ms | 100 / 0 / 0 |
| F3 | does not count (idle) | +0.3 s | +0.4 s | +0.7 s | 1 / 1 | 392 / 479 / 663 ms | 758 / 257 ms | 100 / 0 / 0 |
| **F4** | **counts** | +0.4 s | +11.3 s | **+11.7 s** | 2 / 1 | 449 / 10 805 / 11 737 ms | 758 / 257 ms | 100 / 0 / 0 |
| **F5** | **counts** | +0.5 s | +10.1 s | **+10.4 s** | 2 / 1 | 430 / 9 377 / 10 317 ms | 758 / 257 ms | 100 / 0 / 0 |
| **F6** | **counts** | +0.2 s | +9.9 s | **+10.2 s** | 2 / 1 | 435 / 9 767 / 14 329 ms | 758 / 273 ms | 100 / 0 / 0 |

- **3 counting runs in 6 attempts; each 100 / 0 / 0 and under 30 s.** ADR-031 expected about 10 s.
- Each counting run, in the Pixel's log: our drop (a hang-up), the iPhone's mesh frame first ("mesh frame before
  the link is Ready, dropped"), its LINK_HELLO ignored ("stuck reopen forced", 1 since armed), the drop's hang-up
  answered `hang-up not confirmed: PeripheralDisconnectTimeoutException` 5 s later, the link state machine hangs up
  the reopened link, the iPhone reconnects.
- F1 was idle because its burst had ended before the drop. F2 and F3 were idle because, after our held hang-up,
  the iPhone's LINK_HELLO came first (77 ms after the hang-up in F2), before any mesh frame (flag 7).
- Every attempt: `write failed, hanging up` 0, `write not ready` 0, `notify busy` 0, `notify threw` 0, no lane
  stuck, no GATT server restart, no FATAL EXCEPTION, no short link, no LinkDown 4-7 s after a hang-up.
- F6: after its recovery, 28 s of link churn (flag 3).

### D: the Pixel drops its links (debug drop)

`run.sh V3D<n> D a|i 3m`: 100 texts 100 ms apart, the Pixel's drop about 3 s in.

| Run | Sender | Pixel role at drop / after | LinkDown | Link | Session | Hang-ups / not confirmed | Latency p50 / p95 / max | Hop-ack max | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|---|
| D1 | Pixel | Central / Central | +0.5 s | +3.4 s | +3.6 s | 1 / 0 | 267 / 3 151 / 3 405 ms | 758 / 273 ms | 100 / 0 / 0 |
| D2 | Pixel | Central / Central | +0.3 s | +2.9 s | +3.0 s | 1 / 0 | 256 / 2 800 / 3 014 ms | 758 / 273 ms | 100 / 0 / 0 |
| D3 | Pixel | Central / Central | +0.2 s | +3.2 s | +3.2 s | 1 / 0 | 261 / 2 963 / 3 246 ms | 758 / 273 ms | 100 / 0 / 0 |
| D4 | iPhone | Central / Peripheral | +0.2 s | +9.6 s | +9.9 s | 1 / 0 | 263 / 9 918 / 10 124 ms | 758 / 273 ms | 100 / 0 / 0 |
| D5 | iPhone | **Peripheral** / Peripheral | +0.2 s | +0.3 s | +0.8 s | 1 / 1 | 276 / 830 / 1 178 ms | 758 / 273 ms | 100 / 0 / 0 |
| D6 | iPhone | **Peripheral** / Peripheral | +0.3 s | +10.4 s | +10.7 s | 1 / 1 | 295 / 414 / 436 ms | 758 / 273 ms | 100 / 0 / 0 |

- All six 100 / 0 / 0, recovery 0.8-10.7 s; the Pixel was the peripheral at the drop in D5 and D6 (the plan asks
  for at least 2). V2's D6 (105 s) did not recur.
- V2's 5 s gap between Link and Session on Pixel-central recoveries is gone: D1-D3 had the session 0.0-0.2 s after
  the link (connect 1.7-1.8 s). The hang-ups of D1-D4 were the Pixel's as central: none "not confirmed".
- D5: a reopen on the held connection (0.8 s). D6: a new connection after the 5 s hold (10.7 s). Neither link
  dropped about 5 s after the hang-up.
- Every run: one handshake, no SessionDown after LinkReady, no hello or reopen timeout, no `close link:`, no
  Duplicate, no short link, no FATAL EXCEPTION.

### K: the receiving iPhone killed and relaunched

`INTERVAL=250 run.sh V3K<n> K a 3m`: the Pixel sends 100 texts 250 ms apart; the iPhone is killed about 3-6 s in
and relaunched 8 s later. Recovery from the Pixel's LinkDown.

| Run | Link | Session | iPhone start to LinkReady (its clock) | Mark to kill / kill to relaunch (Mac, harness) | Hang-ups / not confirmed | Latency p50 / p95 / max | Hop-ack max | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|
| K2b | +13.6 s | +13.9 s | 3.5 s | 3.4 s / 9.9 s | 0 / 0 | 4 064 / 13 414 / 14 192 ms | 758 / 696 ms | 100 / 0 / 0 |
| K3 | +16.3 s | **+16.5 s** | 3.9 s | 5.4 s / 12.1 s | 0 / 0 | 6 982 / 16 205 / 17 027 ms | 764 / 811 ms | 100 / 0 / 0 |
| K7 | +15.0 s | **+15.2 s** | 3.5 s | 5.2 s / 11.4 s | 0 / 0 | 5 700 / 14 853 / 15 655 ms | 764 / 746 ms | 100 / 0 / 0 |
| K8 | +24.6 s | **+25.0 s** | 12.8 s (its first link did not finish) | 6.5 s / 11.8 s | 4 / 3 | 16 408 / 25 173 / 25 459 ms | 820 / 905 ms | 100 / 0 / 0 |

- All four 100 / 0 / 0 and under 30 s from the LinkDown (V2: 23-40 s). From the Mark (the kill came 3.4-6.3 s after
  it): K2b 17.2 s, K3 21.6 s, K7 20.3 s, **K8 31.3 s (OVER30s)**; the plan's K rule counts from the LinkDown. The Pixel was the peripheral before and after every run.
- Kill to relaunch includes the 8 s wait: devicectl takes about 2-4 s to launch. In K2b, K3 and K7 most of the
  recovery is the harness (about 10-12 s until the relaunched iPhone is back) plus the iPhone's 3.5-3.9 s to
  LinkReady.
- K2b, K3, K7: no hang-up of ours (the kill closed the connection from the iPhone's side), one handshake, no
  `close link:`.
- K8: the stranded notification case and a deferred GATT server restart (flag 4): 2 handshakes, SessionDown after
  LinkReady 2, one GATT server connection of 43 ms.

### B: the Pixel's Bluetooth off for 10 s

`run.sh V3B<n> B a|i 3m`: 100 texts 100 ms apart, Bluetooth off about 3-10 s in. Recovery from the Pixel's LinkDown.

| Run | Sender | Pixel before / after | Advertisement seen | Link | Session | Latency p50 / p95 / max | Hop-ack max | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|---|
| B1 | Pixel | Peripheral / Central | +10.6 s | +13.1 s | +13.3 s | 9 625 / 13 435 / 13 796 ms | 820 / 905 ms | 100 / 0 / 0 |
| B2 | Pixel | Central / Central | +10.6 s | +13.0 s | +13.3 s | 9 306 / 13 269 / 13 567 ms | 820 / 905 ms | 100 / 0 / 0 |
| B3 | Pixel | Central / Central | +10.4 s | +12.7 s | +12.8 s | 9 081 / 13 047 / 13 401 ms | 820 / 905 ms | 100 / 0 / 0 |
| B4 | iPhone | Central / Central | +10.3 s | +12.6 s | +12.8 s | 288 / 12 893 / 13 203 ms | 820 / 905 ms | 100 / 0 / 0 |
| B5 | iPhone | Central / Central | +10.2 s | +12.6 s | +12.8 s | 8 591 / 12 796 / 13 110 ms | 820 / 905 ms | 100 / 0 / 0 |
| B6 | iPhone | Central / Central | +10.3 s | +12.7 s | +12.9 s | 266 / 13 055 / 13 262 ms | 820 / 905 ms | 100 / 0 / 0 |

- All six 100 / 0 / 0, recovery 12.8-13.3 s: the advertisement seen 10.2-10.6 s after the LinkDown (the 10 s off
  included), a connect of 2.3-2.4 s, the session 0.1-0.3 s after the link.
- Every run: one connect, one handshake, no hello or reopen timeout, no `close link:`, no lane stuck, no GATT server
  restart (the server registered once when Bluetooth came back), no short link, no hang-up of ours.
- B2: one `write failed, hanging up` at the moment the Bluetooth went off (the Pixel was writing as central).

### C: chat bursts at 0 ms (the 8 s write cap) and the 5 min idle check

`INTERVAL=0 run.sh V3C<n> N a|i 3m`: 100 texts at 0 ms, no disruption. The Pixel was the central (the link from
B6's recovery) and the iPhone stayed on the same link through all six runs.

| Run | Sender | Burst delivered in | Latency p50 / p95 / max | Priority (Pixel) | Hop-ack max | Delivered / dup / lost |
|---|---|---|---|---|---|---|
| C1 | Pixel | 2.2 s | 1 106 / 1 739 / 1 740 ms | HIGH 1, BALANCED 1 | 820 / 905 ms | 100 / 0 / 0 |
| C2 | Pixel | 2.3 s | 936 / 1 618 / 1 811 ms | HIGH 1, BALANCED 1 | 820 / 905 ms | 100 / 0 / 0 |
| C3 | Pixel | 2.0 s | 1 038 / 1 616 / 1 620 ms | HIGH 1, BALANCED 1 | 820 / 905 ms | 100 / 0 / 0 |
| C4 | iPhone | 2.2 s | 1 136 / 1 969 / 1 970 ms | HIGH 1, BALANCED 1 | 820 / 905 ms | 100 / 0 / 0 |
| C5 | iPhone | 2.1 s | 1 157 / 1 880 / 1 883 ms | HIGH 1, BALANCED 1 | 820 / 905 ms | 100 / 0 / 0 |
| C6 | iPhone | 2.0 s | 1 133 / 1 877 / 1 878 ms | HIGH 1, BALANCED 1 | 820 / 905 ms | 100 / 0 / 0 |

- **No early close from the 8 s cap**: in every run `write not ready after` 0, `notify busy for` 0, `write failed` 0,
  `close link:` 0, `disconnect (link state machine)` 0, no LinkDown, SessionDown or new LinkReady on either phone.
  No new early close compared with V2; nothing needs a release rerun.
- **C6 idle, 5 min with nothing sent** (17:45:51-17:50:51, Mac clock): the Pixel's Timeline gained no entry (no
  LinkDown, no LinkReady); the Pixel log (BleRadio, LinkManager, GATT server, crashes) had no line at all: no
  `close link:` (so no Silent), no priority request (the keepalive never raised HIGH), no warning; the iPhone's
  Timeline had no new LinkReady. **Pass.**

### R7 watch (Ruslan's rules for block D)

| Rule | Result |
|---|---|
| Short links (a new link ending within about 100 ms) | none in the Timeline in any run; one GATT server connection of 43 ms in K8, at the GATT server restart (flag 4) |
| "hang-up not confirmed" | 1 per peripheral hang-up: F1-F6, D5, D6; K8 3 of 4 (the 4th unanswered before the restart). Never more than 2 per hang-up; with a stall only in K8 (a stuck notification lane) |
| Recovery over 15 s | none in D or F; K3 16.5 s, K7 15.2 s, K8 25.0 s; the P drops 16.3 and 15.9 s (informal) |
| REOPEN<2s | not observed. This is not proof that the damping held |
| A link dropped about 5 s after a hang-up | none |
| A peripheral hang-up that takes effect (no "hang-up not confirmed") | **not observed in block D**: every peripheral hang-up of the Pixel was held (`PeripheralDisconnectTimeoutException`) or unanswered |

`r7watch.py` was changed during part K (script only, no build change): it now also counts the radio's own hang-ups
(the system's `cancelConnection()` lines) and takes "notification lane stuck" as a stall. F1-F6 and D1-D6 were
recomputed with it; no figure or flag changed.

### Flags for the radio engineer

1. **Duplicate switch with no disruption (P1a).** While a Pixel-central link was up, the iPhone kept starting
   connects as central (its links L11-L14); the one that completed won the duplicate rule, and the
   Pixel became the peripheral. No text lost.
2. **Drop recoveries of about 16 s with the Pixel as peripheral (P, informal):** 16.3 s and 15.9 s. In the D matrix
   the peripheral recoveries were 0.8-10.7 s.
3. **F6 link churn after the recovery** (Pixel Timeline from the Mark): session up at +10.2 s on a peripheral link;
   at +19.7 s the Pixel also connects as central; at about +21.9 s `close link: Duplicate` closes the working link
   and keeps the new one, whose hello never finishes; LinkDown and SessionDown at +25.8 s; session up at +30.45 s on
   a central link; a peripheral link replaces it (Duplicate) at +30.9 s; LinkDown and SessionDown at +35.0 s; session
   up at +38.5 s. Two extra handshakes and the Pixel's one `linkUnexpectedEvents`; no text lost. Not seen again.
4. **K8: stranded notification and a deferred GATT server restart.** The relaunched iPhone central (same address)
   met "notification lane stuck"; the radio hung up and restarted the GATT server after the hang-ups' 5 s hold. A
   second restart planned during the first ("restarted less than 10 s ago, restart in 9950 ms") **fired on the
   session that had recovered** (session up at +25.0 s from the LinkDown) and ended it twice (+25.8 s, +30.8 s).
   The first restart also produced a 43 ms GATT server connection. Recovery 25.0 s: passes. Not seen in B or C.
5. **Recoveries over 15 s that pass:** K3 16.5 s, K7 15.2 s, K8 25.0 s (K3 and K7 mostly the kill-and-relaunch
   harness).
6. **Every peripheral hang-up of this Pixel was held** (`PeripheralDisconnectTimeoutException` after 5 s, or no
   answer). With R7 it costs nothing (no link dropped 5 s later; recovery 0.3-11.7 s), but it suggests Play services
   always holds the connection on this phone. A peripheral hang-up that takes effect was not observed.
7. **Forced D6 is rarer with R7:** 3 of 6 attempts were idle; twice the iPhone's LINK_HELLO came before any mesh
   frame, 77 ms after the held hang-up (F2).
8. **Not observed** (not proof): REOPEN<2s on central links; short links in the Timeline.

### Not run

| Item | Reason |
|---|---|
| P2 by hand: Ruslan pastes `TPa0`; the UI's answer to a 4 097-byte text | The text was sent with the burst deep link instead; the refusal is known only from the log line "burst 1 not committed". The UI's answer needs Ruslan |
| P2's priority check (HIGH for a single 4 096-byte text) | The Pixel was the peripheral; 3 drops did not make it the central. Not testable for one text; HIGH did show in every Pixel-central burst (P1a, D1-D3, B, C) |
| Blocks M (A1, R1-R5), R (S1, T1-T6, I1) and E | Not part of block D; next |

### Verdict for block D

Block D passed its criteria on `e449c55`, debug, Blue Falcon 3.8.2, 3 m: F has 3 counting runs (each 100 / 0 / 0,
under 30 s); D1-D6, K2b/K3/K7/K8 and B1-B6 are each 100 / 0 / 0 and under 30 s with no unexpected link event added;
C1-C6 had no early close and C6's 5 min idle was clean. 2 640 texts in the automated runs, 0 duplicated, 0 lost, no
FATAL EXCEPTION. `duplicateMessagesReceived` (texts the receiver saw again and did not store) rose on the Pixel to 3 (F3, D4,
B5 one each) and on the iPhone to 2 before the K kills (D2, D3) and 16 after its last restart (13 in K8, 2 in
B1, 1 in B3); none was stored twice. **M2 is not done**: blocks M, R and E have not run.

### Block M: manual runs (A1, R1-R5), 2026-12-10 18:19-19:09

| | |
|---|---|
| Build | **debug at `e449c55`**, Blue Falcon 3.8.2, for every row (R4 reinstalled the same build from the worktree at `e449c55`; `git diff e449c55 -- '*.kt'` empty). Scripts from `1701d98` |
| Distance | about 3 m in every row; both apps in the foreground |
| Driver | `scripts/device-test/manual.sh 3m` (trigger texts "go0".."go5" typed by Ruslan on the iPhone); the R3 redo from a copy of its R3 step with trigger "go3b" and tag R3b (see R3b). Logs `build/device-test/runs/manual-blockM-1.log`, `manual-r3b.log`, Pixel logcat `manual-logcat-a-blockM-1.txt`, `manual-logcat-a-r3b.txt` (not committed) |
| Screens | iPhone Auto-Lock Never. Pixel screen timeout 30 min (as found at 18:17; not changed by us). `scripts/device-test/keepawake.sh`: a wake key every 10 s, every tick logged; no input event into the app except a Shift key per tick from 18:18:51 to 18:19:51, before A1 (marked in `wake.log`) |

Clocks: recovery on the Pixel's Timeline. "First sign" is the Pixel's GATT server log line for the iPhone's
reconnect, lined up with the Timeline's LinkDown on the GATT disconnect line (one phone, two time bases:
approximate, ±0.5 s). Latency (send to ack): the sender's database. iPhone figures on its own clock, never mixed.

| Run | Scenario | Sender | Pixel role after | LinkDown to Session | First sign to Session | Latency p50 / p95 / max | Delivered / dup / lost |
|---|---|---|---|---|---|---|---|
| A1 | back swipes over open More menus on the Pixel (5 times, chat list and chat) | - | - | - | - | - | same process (PID before and after), 0 FATAL EXCEPTION: **pass** |
| R1 | iPhone Bluetooth off 10 s in Settings (the iPhone app goes to the background) | Pixel | Peripheral | 21.7 s | ~3.8 s (GATT reconnect 17.9 s after the disconnect) | 24 984 / 26 895 / 27 112 ms | 100 / 0 / 0 |
| R2 | as R1 | iPhone | Peripheral | 16.0 s | ~4.7 s (GATT reconnect 11.3 s after) | 2 661 / 16 794 / 17 177 ms | 100 / 0 / 0 |
| R3 | metal box only, lid closed | Pixel | Peripheral | no LinkDown | - | 394 / 428 / 452 ms | 100 / 0 / 0, **invalid: no link loss** |
| R3b | foil 3-4 layers + metal box, lid closed, 3 m; shield check passed | Pixel | Peripheral | 62.1 s | ~3.4 s (GATT reconnect 58.7 s after) | 51 374 / 63 054 / 64 263 ms | 100 / 0 / 0 |
| R4 | Pixel reinstall without permissions; Allow in the app's prompt | Pixel | Peripheral | from its Mark (after the grant): 13.8 s | - | 379 / 505 / 505 ms | 20 / 0 / 0; SCAN, CONNECT, ADVERTISE false before launch, all true 12 s after it |
| R5 | Pixel `adb reboot` and PIN unlock, **while the Pixel was the peripheral** (see Not run) | iPhone | Peripheral | from the app's start: 11.7 s | GATT reconnect 10 s after the app's start | 292 / 433 / 433 ms | 20 / 0 / 0 |

- The plan's rule for R1-R3: 100 / 0 / 0 and recovery under 30 s, R3 counted from when the box is opened. R1
  21.7 s and R2 16.0 s count from the LinkDown and include the 10 s off. R3b counts from the box opening: the
  Pixel's first sign of the iPhone (19:08:14 Pixel clock; Ruslan's "done with 19:08" agrees) to the session,
  about 3.4 s. The iPhone was shielded about 55-59 s, not the planned 20 s; the 62.1 s from the LinkDown includes it.
- From the Pixel's Mark (set at the trigger), R1 is 42.2 s and R2 33.0 s: Bluetooth went off 20.6 s and 17.1 s
  after the Mark (the relay to Ruslan), not about 3 s. The pass rule counts from the LinkDown.
- The iPhone's own clock (central in every row): R1 4.5 s and R2 5.4 s from a LinkDown it records only after
  Bluetooth is back; R3b 62.9 s (5 connect attempts); R4 41.5 s and R5 53.0 s cover the Pixel being reinstalled or
  rebooted. None is a recovery figure.
- Latency in R1 and R3b: most of the burst waited out the outage (Bluetooth off late in R1; 55-59 s shielded in R3b).
- R3 shield check (no burst, 19:01): with the iPhone in foil and the box, the Pixel logged the GATT disconnect,
  LinkDown and SessionDown at 19:01:29 and no reconnect for at least 25 s; after unwrapping it reconnected at 19:03:57.
- R3b ran with trigger "go3b" and tag R3b: "go3".."go5" and the R3 texts from the first session were already
  stored, and `manual.sh 3m 3` would have fired R3, the R4 reinstall and the R5 reboot at once.
- The iPhone was unreachable from the Mac (devicectl "unavailable") for a few minutes after R3b; its stats and
  database were pulled once it was back. The counts above come from both databases.
- Delivery stats (P3), every row, both phones: `noHopAckTimeoutsOpen/Max` 0/0, `noHopAckLinksEnded` 0,
  `hopAckTimeoutsInARowOpen/Max` 0/0, `5to10s`, `Over10s`, `Unmeasured` 0. `hopAckLatency1to5s`: Pixel 4 (R1),
  iPhone 1. `hopAckLatencyMaxMs` Pixel / iPhone: R1-R3 1 077 / 1 106 ms, R3b 637 / 1 106, R4 212 / 1 106 (a new
  Pixel process after the reinstall), R5 156 / 1 106 (new after the reboot). Pixel counters count from 17:58 (see
  operator events), the R4 reinstall and the R5 reboot.
- `duplicateMessagesReceived` (seen again, not stored): Pixel 3 by R2; iPhone 16 to 17 in R3b. Nothing was stored
  twice. `linkUnexpectedEvents`: Pixel 1 already at the end of R1 (cause not identified, between 17:58 and R1),
  0 after R4 and after R5; iPhone 0.
- Pixel log in every row: 0 FATAL EXCEPTION, 0 "hang-up not confirmed", 0 lane stuck, 0 GATT server restart,
  0 write failed, 0 priority request. One `close link: Duplicate` at 18:23:27, before R1, with no text in flight.

**Operator events (not failures):**

| Time | Event |
|---|---|
| 17:58:18 | Ruslan force-stopped the Pixel app (planned); it started again at 17:58:21. The Pixel's counters restart here |
| 18:12:12, 18:12:25 | The Pixel's screen was turned off by a user action twice (event log reason 2, the power button), and the keyguard showed. Ruslan unlocked it at 18:13:03. The wake loop had missed no tick |
| about 18:16 | The Pixel dropped off USB (no adb device); the first block M start at 18:16:15 was stopped (logs kept as `manual-aborted-1816.*`) and restarted from A1 at 18:19:15 |
| 18:37-18:47 | "go4" was not sent from the iPhone the first time; R4 started on the second go4 at 18:47:40 |
| 18:54:14-18:54:21 | R5: after the reboot Ruslan unlocked the Pixel with the PIN (keyguard after a reboot: planned) |

### Not run (block M)

| Item | Reason |
|---|---|
| R5 as planned: the Pixel restarts while it is the central (the iPhone peripheral) | Three drops each ended with the iPhone as the central again (the same role race as in P and flag 1); `manual.sh` rebooted anyway, so R5 ran with the Pixel as the peripheral. A way to make the Pixel the central first is needed |
| R3 with the metal box alone | Run, but no link loss: invalid; replaced by R3b |
| Blocks R (release: S1, T1-T6, I1) and E | Next |

### Verdict for block M

A1, R1, R2, R3b and R4 meet their pass rules on `e449c55`, debug, Blue Falcon 3.8.2, 3 m; R5 delivered 20 / 0 / 0
after the reboot but not in the planned role. 440 texts, 0 stored twice, 0 lost, no FATAL EXCEPTION. **M2 is not
done**: R5 as planned and blocks R and E have not run.

### Block R: release builds (S1, T1-T6), 2026-12-10 23:13 to 2026-12-11 00:42

| | |
|---|---|
| Build | **release at `e449c55`** on both phones, Blue Falcon 3.8.2, no build change for blocks R and E. Android: `assembleRelease` from the worktree, signed with the local debug keystore, installed by Ruslan with `dt.sh install a --release` at 23:28:51 over debug (not debuggable; APK SHA-256 prefix 9978dbd3, the same as the worktree APK; signing certificate the same as the debug APK). iOS: Release from `e449c55`, installed over debug at 23:15:22. Not used: Ruslan's Android Studio APK from `main` (with 1e05895, his own key), not installed |
| Identity | kept on both phones (Ruslan: the iPhone shows the chat; the Pixel kept its chat) |
| Distance | about 3 m in every row |
| Roles | the iPhone was the central in every row (link up 23:29:15 after the install); the Pixel never was |
| Logs | `build/device-test/runs/S1/`, `runs/T/` (Pixel logcat, `ucfeed.log`, iPhone database pulls `pull-002947`, `pull-003924`), `wake.log` (not committed) |

Clocks: S1 and the link lines are on the Pixel's clock; T1-T6 delivery figures are from the iPhone's database
(its clock); `ucfeed.log` is the Mac's clock. No row mixes them. A release Android build cannot be pulled with
`run-as`, so the Pixel's database (T1-T3 sender, T4-T6 receiver) waits for block E.

| Run | Scenario | Sender | Measured | Result |
|---|---|---|---|---|
| S1 | Pixel screen off and locked about 40 min (23:39:03 to 00:19:33, keyguard 23:39:04, unlocked 00:19:37); wake loop stopped 23:38:52, restarted 00:19:49 (logged in `wake.log`). iPhone app killed from the Mac at 00:14:20 and relaunched at 00:14:32 | - | Pixel GATT disconnect 00:14:20.8, GATT connect 00:14:34.2 with the iPhone as the central: 13.4 s disconnect to reconnect, including the 10 s wait. BtScan "cannot start unfiltered scan in screen-off, resumed later" for our app at 23:54:07 and 00:19:08 | no pass rule. **Pixel scan while locked not exercised** (the iPhone reconnected as central). Radio lines 23:39 to 00:14:20 not recorded (see gap) |
| UC | Universal Clipboard check, one short text, Mac to iPhone | iPhone | text loaded 00:32:54 (Mac), pasted by Ruslan | **pass** ("UC ok"). The text was also sent: delivered 00:33:33 (iPhone clock), one 14-byte row in the chat |
| T1-T3 | 3 bursts of 5 texts of 4096 bytes (TPa1-1..TPa3-5), pasted by Ruslan from files on the Pixel | Pixel | iPhone received 15 / 15, all 4096 bytes, 0 stored twice. Receive gaps (iPhone clock): burst 1 21.8-37.8 s, burst 2 19.8-36.8 s, burst 3 9.9-19.4 s; between bursts 32.3 and 13.7 s | received 15 / 0 dup / 0 missing on the iPhone. Sender delivery state and send to ack: block E |
| T4-T6 | 3 bursts of 5 texts of 4096 bytes (TPi1-1..TPi3-5), via `ucfeed.sh` and Universal Clipboard | iPhone | iPhone sent 16 rows for 15 tags, all 4096 bytes, all DELIVERED; send to delivered 0.91-1.09 s. Send gaps (iPhone clock): burst 1 5.6-7.3 s, burst 2 4.4-6.2 s, burst 3 4.0-6.5 s; between bursts 57.4 and 38.0 s | 16 / 0 / 0 from the iPhone side. TPi3-5 sent twice by the operator (two message ids, 3.4 s apart; the clipboard still held it after the feed ended): not a protocol duplicate. Pixel stored count: block E |

- Gaps in T1-T6 were set by the paste pace, not by the radio: these were not tight bursts. Block E throughput
  figures will be labelled that way.
- Link ends on the Pixel (our process only; the same tag also carries Google Play services' GATT server):
  - T1 start: three connect callbacks within 44 ms at 00:23:58.8, priority HIGH 00:23:59.1, `close link: Duplicate`
    00:24:01.3 and 00:24:04.9, GATT disconnects 00:24:05.3 and 00:24:09.0, reconnect 00:24:09.5. TPa1-1 was
    delivered (received 00:24:02.3, iPhone clock). No link end from 00:24:09.5 to the end of T3 (00:29:32).
  - Before T4: link up 00:34:22.6, `close link: Duplicate` 00:34:25.8, GATT disconnect 00:34:30.0. No link end
    during T4-T6 (00:36:06 to 00:38:55, iPhone clock), no BleRadio warning or error, 0 AndroidRuntime errors.
  - Pixel process unchanged from 23:29:05 to the end; 1 connected device at 00:40.
- Priority: 16 HIGH requests for the 15 Pixel-sent texts (one extra after the 00:24:09 reconnect), each followed
  by BALANCED about 5.6 s later; 0 requests during T4-T6. Priority on send: **not tested (Pixel not central)**.
- Capture gap: the S1 logcat filter expected a space after the tag (threadtime writes a colon), so BleRadio,
  LinkManager and GATT lines from 23:39 to 00:14:20 were not recorded. Recovered from the buffer from 00:14:20; the
  T capture holds tagged lines from 00:23:10 (nothing tagged was logged about 00:20 to 00:23:10).

**Operator events (not failures):**

| Time | Event |
|---|---|
| 23:13:07, 23:14:22 | Pixel locked with the power button (reason 2); unlocked 23:13:15 and 23:15:19 |
| 23:37:57 | `close link: Duplicate` with no text in flight (idle) |
| from 23:38:02 | the Pixel listed twice in adb (USB and wireless debugging); scripts pinned to USB |
| 00:16:46 | `close link: Duplicate`, GATT disconnect 00:16:50.57 and connect 00:16:50.74, HIGH 00:16:52, BALANCED 00:16:58 |
| 00:33:33 | the Universal Clipboard test text was sent into the chat (plan: delete it unsent) |
| 00:38:54 | TPi3-5 sent a second time from the clipboard |
| 00:42:10 | testing ended for the night: wake loop and T capture stopped; both phones left on the release builds |

### Not run (block R)

| Item | Reason |
|---|---|
| I1: 10 min idle on the release builds | not run (skipped by Ruslan) |
| Block E: debug reinstall over release and the database readout | run on 2026-12-11, see block E below |
| Priority on send with the Pixel as the central | not tested (Pixel not central); the role stays as it is (Ruslan's condition) |
| S1 Pixel scan while locked | not exercised: the iPhone reconnected as the central |

### Verdict for block R

On `e449c55` release, 3 m: S1 recovered in 13.4 s (iPhone central); the iPhone received 15 / 15 TPa texts at
4096 bytes and sent 16 TPi rows, all delivered; no link end during T2-T6. I1 was skipped by Ruslan. The Pixel's
side is read out in block E; the M2 verdict follows it.

### Block E: debug readout of block R, 2026-12-11 10:54-11:56

| | |
|---|---|
| Runs read out | block R (T1-T6) on **release `e449c55`**, 3 m |
| Readout build | **debug `e449c55`** from the worktree (HEAD `e449c55`, no app source changes), installed over release with `dt.sh install a` (10:55:59) and `dt.sh install i` (10:55:59-10:57:01), no uninstall, no prompt |
| Identity | kept on both phones: 1 identity, 1 chat, 7 726 messages in each database; the Pixel's first install date (2026-12-06) unchanged. The Pixel app was relaunched with `dt.sh launch a` at 11:54:55; link up (1 connected device) at 11:55:01 |
| Databases | `build/device-test/runs/E/db/{a,i}/` pulled at 11:55:47 (not committed); `report.py throughput <sender db> <prefix> --receiver <receiver db> --per-burst 5` |

Clocks: every figure is on the sender's clock (T1-T3 the Pixel, T4-T6 the iPhone). kB/s = bytes / (last
delivered_at - first sent_at): **operator paste pace + radio**, because Ruslan pasted each text by hand (send spread
22-115 s per burst). These are not radio throughput figures; send to ack is the radio-side figure.

| Run | Build (run / readout) | Sender | Distance | Per burst: sent, delivered, kB/s over span (send spread) | Send to ack, ms | Delivered / dup / lost |
|---|---|---|---|---|---|---|
| T1 (TPa1) | release `e449c55` / debug `e449c55` | Pixel | 3 m | 5, 5, 0.19 kB/s over 109.69 s (109.14 s) | 1 876, 797, 1 029, 698, 557 | 5 / 0 / 0 |
| T2 (TPa2) | release `e449c55` / debug `e449c55` | Pixel | 3 m | 5, 5, 0.18 kB/s over 115.00 s (114.22 s) | 699, 697, 655, 649, 778 | 5 / 0 / 0 |
| T3 (TPa3) | release `e449c55` / debug `e449c55` | Pixel | 3 m | 5, 5, 0.36 kB/s over 56.12 s (55.60 s) | 713, 696, 723, 773, 520 | 5 / 0 / 0 |
| T4 (TPi1) | release `e449c55` / debug `e449c55` | iPhone | 3 m | 5, 5, 0.76 kB/s over 27.09 s (26.03 s) | 995, 1 050, 934, 1 075, 1 061 | 5 / 0 / 0 |
| T5 (TPi2) | release `e449c55` / debug `e449c55` | iPhone | 3 m | 5, 5, 0.88 kB/s over 23.21 s (22.25 s) | 1 044, 987, 911, 1 022, 965 | 5 / 0 / 0 |
| T6 (TPi3) | release `e449c55` / debug `e449c55` | iPhone | 3 m | 6 (TPi3-5 sent twice), 6, 0.98 kB/s over 25.00 s for 24 576 B (23.97 s); 0.95 kB/s for the 5 planned texts | 1 063, 976, 982, 1 092, 998, 1 036 | 6 / 0 / 0 |

- p95 send to ack (nearest rank, every message of the direction): **Pixel to iPhone 1 876 ms** (15 messages; the
  largest is TPa1-1, sent during the link churn at the start of T1, see block R); **iPhone to Pixel 1 092 ms** (16).
- T6's kB/s is computed by hand from the same database: `report.py` prints "n/a" for a burst with 6 texts (it
  expects 5) and counts "dup 1" for the two TPi3-5 rows. These are two user sends with two message ids, not a
  repeat.
- The Pixel stored all 16 TPi rows: 15 tags, TPi3-5 twice, 16 distinct message ids, the same 16 ids the iPhone
  sent, every body 4 096 bytes; nothing stored twice. The iPhone stored the 15 TPa texts once each (block R).
- The Universal Clipboard text is stored once on the Pixel.

### M2 exit criteria (12-milestones.md) against V3

| Criterion | Result |
|---|---|
| Vectors pass on JDK+BC and CryptoKit | pass: `:core:crypto` 7 tests, `testAndroidHostTest` and `iosSimulatorArm64Test`, 0 failures, at `e449c55` (2026-12-11) |
| Cross-provider transcripts | pass: `:core:protocol` 40 tests incl. `CrossProviderTranscriptTest`, both targets, 0 failures, at `e449c55` |
| Lock icon | pass: shows on both phones (block 1) |
| Raw mode removed from all builds | pass: no raw-mode code in the app sources at `e449c55` (one comment in `MeshPacket.kt` names it); the release builds of block R ran end to end with Noise |
| Device kill and Bluetooth runs recover in < 30 s | pass: K2b, K3, K7, K8 and B1-B6 (block D), R1 21.7 s and R2 16.0 s (block M), all 100 / 0 / 0 |

### Not run (block E and the M2 plan)

| Item | Reason |
|---|---|
| I1: 10 min idle on the release builds | not run (skipped by Ruslan) |
| R5 as planned (the Pixel restarts while it is the central) | not run, moved to M3 (the iPhone always wins central; the role logic is rewritten in M3) |
| Pixel scan while locked (S1) | not exercised: the iPhone reconnected as the central |
| Priority on send with the Pixel as the central | not exercised (Pixel not central) |

### M2 verdict

**M2 is done** on `e449c55` (debug for blocks 1, D and M; release for block R), Blue Falcon 3.8.2, 3 m. Every exit
criterion in 12-milestones.md passed: the vectors and cross-provider transcripts on both providers, the lock icon on
both phones, no raw mode, and every device kill and Bluetooth run recovered in under 30 s with nothing lost. The
release builds delivered 31 texts of 4 096 bytes plus one short text, 0 lost and 0 stored twice; p95 send to ack 1 876 ms
(Pixel) and 1 092 ms (iPhone). Not part of the exit criteria and not run or not exercised: I1 (skipped by Ruslan), R5
as planned (moved to M3), the Pixel's scan while locked and priority with the Pixel as the central. The M3 notes in
12-milestones.md and the block R link churn (00:23:58 and 00:34:22) go to M3's `LinkManager` work.

## PR #5 (chat extensions): 2026-12-11 and 2026-12-12, partial

Ruslan ended the phone testing before the run was complete. What is missing moves to one combined device run after
all features are in (checklist at the end of this section).

| | |
|---|---|
| PR build | **debug `f632d99`**: the Pixel from 2026-12-11 21:07, the iPhone from 21:28 |
| Older peer (phase A) | **debug `4f1797a`** (main) on the iPhone, 2026-12-11 21:05 to 21:28 |
| Distance | about 3 m, clear line of sight, nothing between the phones (Ruslan, confirmed on both days) |
| Connection to the Mac | Pixel: adb over wireless. The Pixel was driven with adb taps and typing |
| Pixel reboot | **2026-12-12 about 19:49, a system update (OTA)**. Every row says whether it ran before or after it |
| Evidence | databases of both phones, stats counters, screenshots (not committed). Times on one row come from one clock |

Distance, line of sight and adb over wireless are the same in every row below. "P" is the Pixel, "i" is the iPhone.

### Phase A: older peer (case 7), before the reboot

Builds: P `f632d99`, i `4f1797a`.

| Row | Sender | Measured | Result |
|---|---|---|---|
| X7a: 20 texts, 250 ms apart | P | 20 / 0 / 0 delivered / duplicates / lost; send to ack p50 267 ms, max 346 ms | pass |
| X7i: 20 texts, 250 ms apart | i | 20 / 0 / 0; p50 290 ms, max 592 ms | pass |
| Reply | P | delivered; `reply_to` stored on P; a plain text on i | pass |
| 4 reactions on one text | P | chips "waiting to be delivered"; 1 REACTION pending; 0 packets out in the 3 min 20 s between the two readings | pass |
| Delete for everyone | P | gone on P, DELETE pending, 0 packets out; the text stays on i | pass |
| Read mark | P | owed on P, `readsSent` 0 | pass |
| Typing, 30 s | P | 0 packets out, but no proof that the text was in the composer | **not confirmed** |
| Privacy page | P | opens; the Typing indicator switch goes off and on. Read receipts not switched | pass (typing switch only) |
| Reply menu on the old build | i | - | not run (needs a downgrade now) |

Only evidence that typing is not sent to an older peer: the host test `typingIsNotSentToAPhoneThatDoesNotAnnounceIt`.
`malformedPayloads` stayed 0 on the iPhone.

### Upgrade of the iPhone, schema 1 to 5, before the reboot

Builds: i `4f1797a` to `f632d99`, P `f632d99`.

| Check | Measured | Result |
|---|---|---|
| Schema, identity | 1 to 5; identity row unchanged | pass |
| Messages | 7 772 to 7 766; the 6 missing texts are the targets of the 4 queued DELETEs | pass |
| Queued events (4 DELETE, 2 REACTION) | each DONE after 1 attempt; no deleted text was back on 2026-12-12 at 22:30 | pass |
| Owed read mark | went out; all 20 X7i texts READ on i | pass |

The Pixel was already at schema 5 (a build reported by Ruslan as `ace83ae`, not verified), so its own 1 to 5 upgrade
was not watched. Its identity and messages were unchanged by the install of `f632d99`.

### Phase B: both phones on `f632d99`

| Case | Row | Reboot | Measured | Result |
|---|---|---|---|---|
| 2 | P removes one reaction in the "who reacted" list | before | both databases: 4 to 3 | pass |
| 2 | P adds up to 8 with the "+" picker | before | 8 on P at once; i had 5 at 08:27 and 8 at the next reading (21:57). One event took 3 attempts (below) | pass, slow once |
| 2 | +N chip opens who reacted (P) | before | own first, then the peer | pass |
| 2 | P tries a 9th | after | refused, nothing sent, 8 on both phones; no message on the screen | pass |
| 2 | Reactions made by hand on i (unscripted) | before | 4 reactions on 2 texts, the same on both phones | pass |
| 1 | P deletes `X7i 17/20` on this phone only | after | gone on P, still on i | pass |
| 4 | P types, then clears | after | composer text confirmed; i: "typing…", then "Nearby" | pass |
| 4 | P stops, text stays | after | composer text confirmed; "typing…" gone by the screenshot about 25 s later (limit 15 s) | pass |
| 4 | P types, then sends | after | composer text confirmed; "typing…", then "Nearby"; text delivered | pass |
| 4 | P types, then leaves the chat | after | composer text confirmed. Runs 2 and 3: one start and one stop packet, "typing…" gone within about 8 s. Run 1: still "typing…" a few seconds after leaving | **open, 2 of 3** |

Run 1 of the last row typed right after sending a text; runs 2 and 3 did not.

### Not run (deferred to the combined run)

| Item | Reason |
|---|---|
| iPhone part 1 (replies, reactions, delete for everyone, delete on this phone, +N list, long-message menu) | not run: skipped by Ruslan |
| iPhone part 2 (typing from the iPhone) | not run: phone testing ended |
| iPhone part 3 (delete with the Pixel offline) | not run: phone testing ended |
| iPhone part 4 (read receipts, Privacy switches) | not run: phone testing ended |
| Case 1, both ways between two PR builds, and a reply whose original is missing | not run |
| Case 2: quick emoji added, then removed from the menu row | not run |
| Case 2 probe: eight thumbs as one reaction, a thumbs-up with tag characters | not tried: the picker shows no free text entry |
| Case 3 (delete for everyone between two PR builds, peer online, offline, queued) | not run |
| Case 5 (read on opening, both switches off) | not run. Only seen: one text read in an open chat became READ on P |
| Case 6 (long-message menu) | not run |
| Case 8 (airtime) | not run: no 60 s baseline without a handshake |
| Case 7 with an old Pixel and a new iPhone | not run: needs a schema downgrade |

### Observations

1. **The surviving link dies about 4.1 s after a duplicate close.** 8 times after the reboot (2026-12-12 21:57 to
   23:25): P closes one link as `Duplicate`, the other one ends 4.06-4.12 s later and a new handshake follows. Same as
   V3 F6; open in `docs/areas/radio.md` (R9 review, finding 1). It also spoils the idle baseline. Not new in this PR.
2. **Stalled link** (before the reboot): one reaction event went out 3 times. Two hop-ack timeouts, 10 s apart, then the
   link went down 10.7 s later. The logs do not show why it stalled.
3. **Freezer kill**: Android killed the app on P on 2026-12-11 at 21:49:53 while it was frozen in the background
   (`FREEZER BINDER ASYNC FULL`, importance 400). Not a crash.
4. **Read receipt as its own packet**: one text read in an open chat cost a DELIVERY_ACK and a READ. The ADR draft
   expects the mark on the ack (0 extra packets). One sample.
5. The message menu stayed open once after Reply; a second try closed it.
6. Screen reader labels of picker emoji are the raw character, not a name.

No `FATAL EXCEPTION` in the captured Pixel logs.

### Verdict

**Not done.** No measured row failed, one is open and one is not confirmed. Cases 3, 5, 6 and 8, the replies between two
PR builds and almost everything sent from the iPhone are not run.

### Checklist for the combined run

- [ ] Case 1: reply with quote, both ways; a reply whose original is missing, both ways
- [ ] Case 2: quick emoji added and removed, both ways; 8 and a 9th from the iPhone; +N list on the iPhone
- [ ] Case 2 probe: eight thumbs as one reaction, thumbs-up with tag characters (needs a debug sender)
- [ ] Case 3: delete for everyone, both ways: online, peer offline, still queued; no text back after 60 s
- [ ] Case 4: typing from the iPhone (clear, 15 s timeout, send, leave the chat)
- [ ] Case 4, open: the Pixel sends a text, types again at once, leaves the chat; count start and stop packets
- [ ] Case 5: read in an open chat and on opening with N unread, both ways; Read receipts off on each phone, then on
- [ ] Case 5: Typing indicator off on each phone
- [ ] Case 6: menu on a 4 KB text tapped at the top, middle and bottom, on both phones
- [ ] Case 7: typing to an older peer with the composer text confirmed; Reply on the old build. Run it before any
      upgrade, because it needs a phone on an old build and no downgrade is allowed
- [ ] Baseline: 60 s idle with no handshake; then case 8, packets per read and per typing event
- [ ] Recheck: the link death 4.1 s after a duplicate close
- [ ] Recheck: the stalled link and the 3 attempts (keep the LinkManager and BleRadio log for the whole run)
- [ ] Recheck: the freezer kill (app in the background for 30 min, then `dumpsys activity exit-info`)
- [ ] Recheck: the read receipt as a separate packet (at least 10 reads in an open chat)
- [ ] Recheck: the message menu staying open after Reply
