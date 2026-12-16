# M3 phase 3 plan: relay over hops

Status: **approved by Ruslan 2026-12-13**, with the three recommendations and his additions below. Base: `main` at `3db8759`.

**Goal:** a message reaches a phone that is not in direct range, through other phones, and the app shows who is
nearby and who is reachable over hops. Routing is decided (ADR-020 B). **Exit:** 7-hop chain in the sim; a 16-node sim with 100 % delivery within
60 % of a plain flood's writes. On the two phones only one hop can be checked, in the combined run; the 3-hop
corridor is before the beta gate.

## Decisions (Ruslan, 2026-12-13)

All three recommendations are approved, with these additions:
- ADR-030 has a paragraph on what a relay sees in plaintext and how replay is prevented.
- Several outgoing links are built and simulated **behind a flag**. The app keeps one until the duplicate-close (F6) fix and the phone test.
- Battery modes come last, but their interface (`PowerProfile`: scan windows, advertising, announce interval) is defined in step 3.1, so
  the relay code never assumes constant scanning.

1. **ADR-030 is still "Proposed".** The explicit nonce and the replay window are in the code since M2. Phase 3 adds its
   handshake resend (3, 6, 12 s) and the stored answer to a repeated message 1. *Recommendation: accept.*
2. **More links before the duplicate-close fix?** Each phone opens one link as central today. A mesh needs two or
   more, but that makes duplicates more frequent, and after a duplicate close the good link also dies about 4 s later. The phone test
   for that is in the combined run. *Recommendation: build the link budgets and test them in the sim with 3 + 3, but keep 1 in the app until
   the test and the fix. Relaying works with one as central and several as peripheral, with gaps in some groups.*
3. **Battery profiles:** the scan windows change how fast phones find each other, and only phones can measure that.
   *Recommendation: last step of phase 3, with the setting in the app, and "Always on" as today until it is measured.*

## Steps

One logical change per commit; each step is reviewed once before its merge (protocol, crypto, radio, component tree).
"Lead" writes the interface first where two areas meet.

| Step | Owner | What | Proof |
|---|---|---|---|
| 3.1 Contracts | lead | `PeerDirectory` and `Reachability` in `core:mesh`, `PowerProfile` in `core:transport`; the `core:domain` types come with 3.8, their first user | compiles |
| 3.2 Relay of directed packets | radio | a packet for someone else goes on: hop + 1, never back on the link it came from, only to the recipient's link when it is a neighbour; hop ack per hop; fragments relayed without reassembly; bounded queues, own traffic first | sim: 3 and 7 nodes in a chain, a ring, loss and duplicates; no loops |
| 3.3 Relay of broadcasts | radio | announces and live texts: signature checked before the relay, suppression when heard on 2 links within 20-80 ms, TTL 5 with 6 or more links; the eviction and replay items open in `docs/areas/radio.md` are decided first | forged and altered packets are not relayed; 16-node cost |
| 3.4 Peer directory | radio | built from relayed announces and links; a kept announce sequence per peer; a hop change is shown only after it holds (10 s rule) | a peer moves from near to far and away |
| 3.5 Sessions over hops | protocol | handshake resend (decision 1); a bound on the sessions map; a session no longer ends with the last direct link | handshake over 7 hops with loss |
| 3.6 Delivery over hops | protocol | "reachable" comes from the directory; the 1 s retry after a link drop becomes a wake-up; retry times for long paths; typing stays direct-only | a text over 7 hops exactly once; partition and rejoin |
| 3.7 Link budgets | radio | central and peripheral limits enforced, `busy` close, slots kept for new neighbours (decision 2) | 3 phones always link in the sim with 2 or more |
| 3.8 App | app | network chip and sheet, "via N hops" in chats, People with its sections, the live area counts over hops | store and mapper tests, two-phone sim |
| 3.9 Cost and limits | validation | 16-node sim: writes against flood, queue sizes, a phone that floods others | the exit criteria above |
| 3.10 Battery profiles | radio + app | decision 3 | host tests; numbers from the combined run |
| 3.11 Network controls | lead (contract), then radio + app | added 2026-12-16 after the design audit, needed before the beta: Settings > Network opens, with the mesh switch and the battery mode of 3.10; "Help relay messages" (C17), pause for 1 h or until turned on, also from the Android notification and a Quick Settings tile. Off and paused hold over a restart. With relaying off the phone still sends and receives its own messages | sim: a phone with relaying off forwards nothing and still delivers its own; mesh off sends nothing at all |

**Order:** 3.1; then 3.2 and 3.5 at the same time; 3.3 and 3.6; 3.4; 3.7 and 3.8; 3.9; 3.10; 3.11. 3.6 uses a fake
directory until 3.4 is merged. At most two engineers work at once.

## Risks

- **Abuse:** a relay spends battery for strangers. 3.2 and 3.3 need a limit per neighbour and per sender, not only a total.
- **The hop count is not signed** (a relay changes it), so any phone can claim a distance. It is shown as information and never used for trust.
- **"Sent" over hops** means that the next phone has the message, not that it is near the recipient. The text in the app stays right; "Delivered" is unchanged.
- **Older builds** do not relay. Both test phones need the same build.

## Conflicts with the second agent

Its six tasks (`handoff-2026-12-13-app-tasks.md`) touch the Chats list. 3.8 changes the same files, so it starts after its tasks 1, 2 and 6 are
merged. Schema 7 is reserved for its task 2; phase 3 takes the next number if it needs one.

## Also open from phase 2

The stall sim on the full stack (messaging), the debug role override, and the duplicate-close fix after the phone test.
