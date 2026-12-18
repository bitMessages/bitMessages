# ADR-043: A link answers its neighbor's keepalive while it is silent

Status: Accepted 2026-12-18 (lead, asked for by Ruslan), not device-verified. Code: branch `m8/radio-recovery`,
commit 21d31f3a. Amends the keepalive rule of document 04 (links) and 08 (stability); the frame does not change.

## Context
Core phone check, night of 2026-12-17 (docs/architecture/14-device-results.md, Pixel 6a and iPhone 16 Pro, 1 m): the
Pixel lay dark without a cable as the peripheral, the iPhone had the app in front as the central. The link dropped every
50-90 s all night, always closed by the iPhone (`REMOTE_USER_TERMINATED_CONNECTION`), and came back within 1-7 s. The
Pixel's `AclDataStat` shows that it sent nothing after the first 10 s of each link while the iPhone sent a few packets
every 15 s. The iPhone hung up about 46 s after the Pixel's last packet: our 45 s silence window.

The writer's 20 s keepalive is a coroutine `delay` on the monotonic clock, which does not advance while an Android phone
dozes. An incoming packet wakes the phone only briefly, so 20 s of awake time never pass and the keepalive never goes out.

## Decision
A link answers a LINK_KEEPALIVE from its neighbor with its own LINK_KEEPALIVE when it has written nothing since the
previous LINK_KEEPALIVE it received, or since the link became Ready (the LINK_HELLO counts as written). The incoming
packet wakes the phone, so the answer is sent while it is awake. The answer itself does not count as written, so a
dozing phone answers every keepalive (every 20 s against the neighbor's 45 s window); a keepalive is never answered by
a keepalive that was itself an answer, so two phones never answer each other in a loop. A link with traffic sends no
extra frame. Our own 20 s keepalive stays. (Review of 2026-12-18, finding 2: counting the answer as written left about
5 s of margin.)

## Alternatives
- An alarm or a wake lock for the keepalive: costs battery on every link and needs Android-only code in `core:transport`.
- A longer silence window: hides the drop but also a dead link, and the iPhone's window would still be ours.

## Consequences
- At most one extra frame per neighbor keepalive, every 20 s, and only on a silent link.
- A dozing phone keeps its link as long as its neighbor is awake. Two dozing phones are not helped: both timers stop.
- Not yet checked: our other `delay`-based timers (the 45 s silence window, the hop-ack watch) under Doze.
- To verify on phones: a night run of 2 h or more, Pixel dark without a cable, with no drops, a Pixel `AclDataStat`
  with tx > 0 about every 20 s, the battery every 30 min and the app's own share of it.
