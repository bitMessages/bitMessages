# Why the surviving link dies 4.1 s after a duplicate close

Analysis only (radio-engineer, 2026-12-13). Background: R9 review finding 1, `docs/areas/radio.md` open items, PR #5
run observation 1 (8 of 8).

## What the records show
- The Pixel closes its central link as `Duplicate`; the survivor is the iPhone's central link to our GATT server. It
  ends 4.06-4.12 s later (V2 K5 4.10 twice, V3 F6 4.07 and 4.10, 2026-12-10 4.08, PR #5 8 times). V2 K6 took 5.4 s.
- Our GATT server and Google Play services' server report `connected=false` within 1-4 ms of each other. So the one LE
  connection under both links ended; it is not our link machine or our server alone.
- The last connection update before the end set a supervision timeout of 720 ms in some cases and 5 s in others. The
  gap stayed 4.1 s.
- No capture has the disconnect reason: they were filtered by tag.

## Causes, most likely first
1. **Android's idle timer, started by our own disconnect.** `CloseLink` ends in `gatt.disconnect()`. That releases
   our only app hold on the shared connection. In AOSP `main`, `gatt_update_app_use_link_flag` then sets an idle
   timeout on the ATT channel, a connection opened by a remote central counts as no hold, and
   `L2CAP_LINK_INACTIVITY_TOUT` is 4 s. The constant fits the gap. Not proven:
   - the Pixel 6a's build may differ from `main`, and the value of GATT's own no-app timeout was not checked;
   - iPhone-only links stay up when idle (5 min in C6) with no hold of ours, which this cause does not explain yet.
2. **The iPhone ends the connection** after our LINK_CLOSE or our client's detach. Our iOS code cannot hang up a
   central, so it would be iOS itself. No known 4 s timer there.
3. **A delayed step in Blue Falcon's Android disconnect** that closes the connection again. Its known waits are 5 s.
4. **Radio loss** (supervision timeout). Nearly ruled out: the gap does not follow the 720 ms or 5 s timeout.

## The shortest measurement
**Debug hook** (debug builds, through `core:debugtools`): `bitmessage://debug/duplicate?keep=0|1` on the Pixel. It
opens one more central connection to the neighbor already linked as our central, past the admission check, once. The
normal duplicate rule then closes it. With `keep=1` the loser still says LINK_CLOSE and leaves the link map, but its
radio disconnect is skipped. It logs the variant, both link ids and which link came up first.

**Capture:** the Pixel's logcat without a tag filter (the Bluetooth stack logs the disconnect reason), and the iPhone
log. If logcat lacks the reason, switch on the HCI snoop log and repeat one A. Both captures hold device addresses:
they stay out of git, and only reason and times go into the results.

| Variant | Runs | Reads |
|---|---|---|
| A: normal close (`keep=0`) | 2 | 0x16 (local host) at about 4 s: cause 1 or 3. 0x13 (remote): cause 2. 0x08: cause 4 |
| B: loser's connection kept (`keep=1`) | 3 | the survivor lives 30 s: our disconnect is the trigger, and B is the fix to propose |

Cause 1 against 3: only in 3 does the app call `disconnect` or `close` again just before the end. Three survivals are
enough because A is already 8 of 8. Before each run the iPhone must be the only central (wait for
`LinkReady/Peripheral` on the Pixel, idle 20 s); no texts in flight; alternate A and B; record the distance.

**Ruslan's time:** about 10 minutes, hands-off after the start: 5 min to install and link, 5 runs of 1 min. Add 5 min
if the snoop log is needed (a developer option he must switch on).

## After it
If B holds, the fix (keep the GATT connection while another Ready link to the same neighbor uses it, and release it
when that link ends) changes §4.1 and needs its own ADR. It should come before a larger central budget, which makes
duplicates more frequent.
