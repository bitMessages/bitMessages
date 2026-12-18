# ADR draft: answer the neighbor's keepalive

Status: draft (radio engineer, 2026-12-18), for the lead.

## Context
Core phone check, night of 2026-12-17: the Pixel (dark, no cable, peripheral) and the iPhone (app in front, central). The link dropped every 50-90 s all night (144 drops in a.log.08, 00:37-03:22), always `REMOTE_USER_TERMINATED_CONNECTION` from the iPhone, back within 1-7 s. The Pixel's `AclDataStat` lines show it sent nothing after the first 10 s of each link while the iPhone sent a few packets every 15 s. The iPhone hung up about 46 s after the Pixel's last packet, which is the 45 s silence window.

The cause: the writer's 20 s keepalive is a coroutine `delay` on the monotonic clock, which does not advance while the phone sleeps. A dozing Pixel wakes for each incoming packet, but not long enough for 20 s of awake time to pass, so it never sends its keepalive.

## Decision
The LINK_KEEPALIVE frame does not change. A link answers a LINK_KEEPALIVE from its neighbor with its own LINK_KEEPALIVE if it has written nothing since the previous LINK_KEEPALIVE it received (or since the link became Ready). The answer is driven by the incoming packet, which wakes the phone. Since an answer counts as a write, two phones never answer each other in a loop. A link with traffic sends no extra frame.

## Consequences
At most one extra frame per neighbor keepalive (20 s). The neighbor's silence window no longer depends on our timers while we sleep. A phone that is awake changes nothing. The frame and the state machine stay the same; only when the frame is sent changes.
