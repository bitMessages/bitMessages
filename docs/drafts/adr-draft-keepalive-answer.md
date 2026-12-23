# ADR draft: answer the neighbor's keepalive

Status: draft (radio engineer, 2026-12-18), for the lead.

## Context
Core phone check, night of 2026-12-17: the Pixel (dark, no cable, peripheral) and the iPhone (app in front, central). The link dropped every 50-90 s all night (144 drops in a.log.08, 00:37-03:22), always `REMOTE_USER_TERMINATED_CONNECTION` from the iPhone, back within 1-7 s. The Pixel's `AclDataStat` lines show it sent nothing after the first 10 s of each link while the iPhone sent a few packets every 15 s. The iPhone hung up about 46 s after the Pixel's last packet, which is the 45 s silence window.

The cause: the writer's 20 s keepalive is a coroutine `delay` on the monotonic clock, which does not advance while the phone sleeps. A dozing Pixel wakes for each incoming packet, but not long enough for 20 s of awake time to pass, so it never sends its keepalive.

## Decision
The LINK_KEEPALIVE frame does not change. When any frame from the neighbor arrives on a Ready link and we have written nothing for 10 s of real time, we queue a LINK_KEEPALIVE. Real time means a clock that runs while the phone sleeps (Android `elapsedRealtime`, Apple `CLOCK_MONOTONIC`). The incoming packet wakes the phone, so the answer goes out even when our own timer is stuck. This rule allows at most one answer per 10 s, so two phones never answer each other in a loop.

The first version answered only a LINK_KEEPALIVE, and only if nothing had been written since the previous one. That left about 40 s between answers against the 45 s silence window. It also gave no answer to a neighbor that writes without a pause and so never sends a keepalive (review 2026-12-18, findings 2 and 3).

## Consequences
At most one extra frame per 10 s per link. The neighbor's silence window no longer depends on our timers while we sleep. A phone that is awake changes nothing. The frame and the state machine stay the same; only when the frame is sent changes.
