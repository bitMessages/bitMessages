# ADR-043: A silent link answers its neighbor after 10 s of real time

Status: Accepted 2026-12-18 (lead, asked for by Ruslan), not device-verified. Code: branch `m8/radio-recovery`,
commits 21d31f3a and 55897fd6. Amends the keepalive rule of document 04 (links) and 08 (stability); the frame does not change.

## Context
Core phone check, night of 2026-12-17 (docs/architecture/14-device-results.md, Pixel 6a and iPhone 16 Pro, 1 m): the
Pixel lay dark without a cable as the peripheral, the iPhone had the app in front as the central. The link dropped every
50-90 s all night, always closed by the iPhone (`REMOTE_USER_TERMINATED_CONNECTION`), and came back within 1-7 s. The
Pixel's `AclDataStat` shows that it sent nothing after the first 10 s of each link while the iPhone sent a few packets
every 15 s. The iPhone hung up about 46 s after the Pixel's last packet: our 45 s silence window.

The writer's 20 s keepalive is a coroutine `delay` on the monotonic clock, which does not advance while an Android phone
dozes. An incoming packet wakes the phone only briefly, so 20 s of awake time never pass and the keepalive never goes out.

## Decision
When any frame from the neighbor arrives on a Ready link and we have written nothing for 10 s of real time, we write a
LINK_KEEPALIVE. Real time is a clock that runs on while the phone sleeps (`bootClock()`: `elapsedRealtime` on Android,
`CLOCK_MONOTONIC` on Apple), not the monotonic clock of the writer's timers. The incoming frame wakes the phone, so the
answer goes out while it is awake. At most one answer per 10 s per side, whatever the neighbor does, so two phones never
answer each other in a loop. Our own 20 s keepalive stays. The frame and the state machine do not change.

Review of 2026-12-18 (`docs/reviews/2026-12-18-m8-radio-recovery.md`): the first rule answered only a keepalive and
counted the answer as a write, so a dozing phone answered every second one (about 5 s of margin to the 45 s window),
and a neighbor that writes without a pause, and so sends no keepalive, was never answered.

## Alternatives
- An alarm or a wake lock for the keepalive: costs battery on every link and needs Android-only code in `core:transport`.
- A longer silence window: hides the drop but also a dead link, and the iPhone's window would still be ours.

## Consequences
- At most one extra frame per 10 s, and only on a link we did not write to for 10 s.
- A dozing phone keeps its link as long as its neighbor is awake. Two dozing phones are not helped: both timers stop.
- Not yet checked: our other `delay`-based timers (the 45 s silence window, the hop-ack watch) under Doze.
- To verify on phones: a night run of 2 h or more, Pixel dark without a cable, with no drops, a Pixel `AclDataStat`
  with tx > 0 about every 20 s, the battery every 30 min and the app's own share of it.
