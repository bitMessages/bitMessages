# Review: link liveness while a hop ack is outstanding

Branch `worktree-agent-a557517c8ac1ef160`, 7c7f5dc, base c3fb2cb. Reviewer, 2026-12-13. One pass.

**Verdict: merge after fixes.** No blocker. Before the merge: findings 2 and 3 (small). Finding 1 needs a decision
and a device check, not a change in this branch.

## What was run
- `:core:transport` 160 and `:core:mesh` 120 host tests pass. The host tests of `core:protocol`, `core:messaging` and
  `core:data` compile. They were not run. iOS was not run.
- Four temporary probe tests on `PairAir` and `LinkReducer` (results below), in a scratch worktree, now removed.
- 8 mutants: 6 killed, 2 survived (finding 5).
- Ownership: no file outside the radio area.
- The engineer's report text was not given to the reviewer. Claims were checked from the commits, the ADR draft and
  `docs/areas/radio.md`.

## Findings

### 1. Major: the early close can start a duplicate-link loop until the other phone's 45 s end
`LinkReducer.kt:434` (`confirmed`, not changed here) with `DefaultLinkManager.kt:289` (`watchAcks`).

Only the side with an outstanding ack closes at 10 s. An idle neighbor keeps its link Ready up to 45 s. If the closing
side is the peripheral and its hang-up does not take (iOS cannot hang up; Android when GMS holds the connection, V2 D6),
the neighbor does not know. The closing phone then connects as central. If the neighbor has the lower `PeerId`, its
stale central link wins the duplicate rule and the new link is closed as `Duplicate`. That close is "on purpose", so
there is no backoff and the next sighting connects again. Before this branch both sides ended at about 45 s, so the
window was small; now it is up to about 35 s.

Evidence, by reducer probe:
- neighbor with the lower id: `[Central/Ready, Peripheral/Closing/Duplicate]`
- the closing phone after that: `backoff={}`, next sighting gives `Connect`

The full two-phone loop was not simulated (`PairAir` has fixed roles). The stale link may also end sooner: the
neighbor's keepalive (20 s or less) reopens the link if its direction works, and a duplicate close often ends the
shared connection after 4 s. In our device pair the iPhone has the lower id, so the case is the Pixel as peripheral
with a held hang-up.

Test: two phones with both roles; the higher id is the peripheral, its hang-up is `Hold.Silent`, the link stalls, it
sends one tracked packet. Count the connects until both are Ready; expect a bounded number (1 or 2). Device: repeat the
forced D6 pattern with the Pixel sending. A fix belongs in the duplicate rule (lead and ADR), not here.

### 2. Minor, fix before merge: `sendAwaitingHopAck` must be abstract
`LinkManager.kt:32`. The default drops the packet id and turns the rule off without a sign. Any implementation or
wrapper that does not override it looks correct and passes its tests. Commit ae2e972 removes such defaults from
`MeshRouter` for this reason. Wrappers made with `LinkManager by real` are fine (delegation forwards the member). The
only class that needs it is `core/messaging` `live/LiveFakes.kt` `FakeLinks`; the protocol-engineer already changes
messaging tests for this branch, so one request covers both.

Test: the compile of `:core:messaging:compileAndroidHostTest` with the abstract member.

### 3. Minor, fix before merge: the text for §4.1 and §8.1 is not in the branch
`docs/drafts/2026-12-13-adr-hop-ack-liveness.md:4` says it changes §4.1 and §8.1, but gives no before/after text, as
ADR-031 does. It could not be compared with the code. The text must say:
- §4.1 `Ready --> Backoff`: add "10 s without a frame other than LINK_HELLO while a hop ack is outstanding".
- §8.1 Liveness: counted from the end of the oldest unacknowledged write or the last inbound frame, whichever is later;
  last fragment only; not handshakes or broadcasts; an ack also ends the wait for earlier packets; else 45 s.

Two statements in the draft are not exact:
- "the radio's own budgets (8 s and 10.5 s) end it": the budget is per segment, and one Blue Falcon call can add up to
  10 s (`BlueFalconRadio.tryWriteCentral` KDoc). A frame of 6 segments can take much longer than 10.5 s. Until its write
  ends, only the 45 s rule covers it.
- Consequences should name the false closes of finding 4 and the loop of finding 1.

### 4. Minor: false closes that remain on a healthy link
All cost one reconnect and a new handshake; none loses a message. They follow from the approved contract.
- **One lost ack, then quiet.** A healthy idle neighbor sends nothing for 20 s. Probe: packet delivered, ack lost, link
  closed 10 020 ms after the send. Messages usually escape, because the 5 s resend has a new id and its ack clears the
  old one (finding "check 2" below). Not covered:
  - packets nobody resends (typing, a session confirmation);
  - a message that is Delivered although its hop ack was lost: it is not sent again, and DELIVERY_ACK does not end the
    wait;
  - a message with an earlier timeout: `hopTimeouts` is reset only by a hop ack (`DeliveryReducer.kt`, `linkDropped`
    keeps it), so after one stall its next resend is due at 10 s, together with the close.
- **The neighbor's ack write waits.** Our own readiness wait is excluded, the neighbor's is not. A peripheral may hold
  one segment for up to 10.5 s before its ack leaves, so we close 0.5 s before that budget ends.
- **Our own process was frozen.** After a thaw the overdue `delay` in `watchAcks` can run before the queued radio
  events, and the ack is already there. By reasoning, not reproduced. The 45 s rule has the same race; 10 s makes it
  more likely. Possible guard: if the deadline was missed by more than 1 s, wait once more for a short time.

Ask the validation-engineer to count the log line `with a hop ack outstanding` in a quiet run of 10 min with single
messages. Test for the second item: `peripheral.writeMs = 10_400` while the peripheral sends its ack.

### 5. Minor: two parts of the change have no test
- `DefaultLinkManager.kt:399` (`lastLive` on arrival): moving it back to the reader passes all tests. Test: a collector
  of `inbound` that blocks for 12 s with its buffer full while the neighbor keeps sending; the link must stay.
- `DefaultLinkManager.kt:313` (`ackWatch?.cancel()` in `drop`): removing it passes all tests. Without it an old watch
  sends `Silent(ref)`, and that event names the radio ref, not the link, so it can end a fresh link on the same ref.
  Test: an unacked packet, a reopen on the same ref at 5 s, then 10 s from the first write: the new link must be Ready.

### 6. Minor: `awaited` has no bound
`DefaultLinkManager.kt:264`. It is cleared with the writer on close. A neighbor that keeps sending but never acks keeps
the link open and the list grows by one small entry per attempt. Delivery's window (16) keeps this slow, so the risk is
low. A cap (drop the second oldest, keep the oldest) or a note is enough.

## Checks with no finding
1. **Healthy links:** queued and slow writes, several outstanding packets, fragments (last one only), reordered acks,
   and an ack before the write report are handled and tested. A duplicate is acked again if it was opened. A packet the
   neighbor cannot open is not acked; its resend clears it. Every build since M2 sends LINK_ACK.
2. **"An ack ends the wait for earlier packets" is sound.** Frames on one link arrive in order, so the ack proves that
   the neighbor read past them. It cannot hide a stall: packets written later stay in the list, and the next silence
   counts from the oldest of them. Mutants 1 and 5 were killed.
3. **Missed closes:** LINK_HELLO does not count (tested with HELLOs every 3 s). A late ack is itself a frame.
4. **Delivery:** at most two attempts go out on the dead link (0 s and 5 s). At the close the entry is requeued and sent
   on the next reachable link; the receiver dedups by message id. Not run end to end with messaging.
5. **Backoff grows.** The attempt count resets only after 60 s Ready, and such a link lives about 10 s. Probe, central,
   every new link Ready and then stalled: Ready-to-Ready gaps 11.2, 12.0, 13.6, 16.9, 23.4, 34.9, 35.0, 35.1 s, so
   about one connect per 35 s at the cap (fixed jitter in the fake). The exception is the peripheral side, which has no backoff (finding 1).
   Recovery for an iOS peripheral that sends: close at 10.0 s, linked again at 17.1 s if the stall ends then, 43.0 s if
   it does not (the central's 45 s rule).
6. **Threading:** `awaited`, `ackWatch`, `readers` and `lastLive` are used only on the serial scope; `send` from other
   threads touches only the queues. A `Silent` already queued before a reopen finds the new link in Hello and is ignored.
7. **ae2e972:** no interface default is left in `MeshRouter` or `MeshRouterFactory`, and the other modules compile.

## Mutants
| # | Change | Result |
|---|---|---|
| 1 | an ack removes only the named packet | killed |
| 2 | count from the start of the write | killed |
| 3 | inbound frames ignored | killed |
| 4 | packet registered after the write | killed |
| 5 | count from the newest write | killed |
| 6 | watch not cancelled on drop | **survived** |
| 7 | `lastLive` at reader time | **survived** |
| 8 | every fragment awaited (mesh) | killed |
