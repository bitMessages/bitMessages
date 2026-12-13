# ADR draft: link liveness while a hop ack is outstanding

Status: **Draft** (radio-engineer, 2026-12-13) of the rule Ruslan approved on 2026-12-12 (12-milestones.md, "M3
decisions" item 4). It settles option C of ADR-031. No frame changes. Changes §4.1 and §8.1.

## Context
ADR-031 ends a link whose neighbor never takes our HELLO (B1) or sends only HELLOs (B2). A Ready neighbor that
stops taking our frames still costs 45 s. In the PR #5 run texts waited on such links.

## Decision
1. A link with a frame that waits for its LINK_ACK closes after 10 s (`LinkLimits.ackSilentAfterMs`) without an
   inbound frame. It ends as by the 45 s rule: hang up, a central backs off, a peripheral session is dead locally.
2. The count starts at the end of the oldest unacknowledged frame's write (its last segment), never at queueing: a
   write may wait long for readiness (see Consequences).
3. Every inbound segment of a frame other than LINK_HELLO restarts the count. The segment counts when the radio
   delivers it, not when the reader gets to it.
4. A LINK_ACK ends the wait for its packet and for every packet written before it on that link: the neighbor read
   past them. Without this, a packet the neighbor could not open (never acked, and sent again under a new id) would
   close an idle, healthy link.
5. Only packets that are acked when all is well count: not handshakes, not broadcasts. A fragmented packet counts
   from its last fragment, because the neighbor acks fragments only once the whole packet opened.
6. An idle link keeps 45 s and the 20 s keepalive.

## Seam
Mesh knows which packets are hop-acked; transport knows when a write ended and sees every LINK_ACK. So mesh hands
the packet id to the link manager (`LinkManager.sendAwaitingHopAck`) and transport does the rest. Messaging does
not change: its 5 s hop-ack timeout still resends, and the link's end requeues at once (ADR-028).

## Consequences
- The wait is per link, not per radio ref (ADR-031 C suggested the ref): a reopen resends everything on the new
  link, and B1 and the reopen damping already bound a chain of reopens.
- A neighbor that answers nothing for 10 s because its app is suspended loses the link and is connected again.
- Until a write ends, this rule does not run and only the 45 s rule covers the link. The radio's budgets (8 s on a
  central write, 10.5 s on a notification) are per segment and bound only the waits: one Blue Falcon call can add up to
  10 s. A frame of several segments can take much longer.
- A phone can now end a link up to 35 s before an idle neighbor does. If its hang-up does not reach the neighbor, the
  duplicate rule refused every new link in that time. `2026-12-13-adr-stale-duplicate.md` fixes that.

## Accepted false closes
Each costs one reconnect and a handshake; no message is lost. The combined device run counts the log line `with a hop
ack outstanding`.
- **One lost ack, then quiet.** The neighbor is healthy and idle, so it sends nothing for up to 20 s. A message
  usually escapes: its resend at 5 s has a new id, and that ack ends the wait. These do not escape:
  - packets nobody sends again (typing, a session confirmation);
  - a message already Delivered, because a DELIVERY_ACK does not end the wait;
  - a message with an earlier hop-ack timeout, whose next resend is due at 10 s, together with the close.
- **The neighbor's ack waits in its radio.** Our own readiness wait is not counted, the neighbor's is. Its LINK_ACK can
  wait up to 10.5 s or more.
- **Our process was frozen or suspended.** After the thaw the overdue timer can run before the queued radio events.
  The 45 s rule has the same race; 10 s makes it more likely. By reasoning, not reproduced.

## Final text

### 04-state-machines.md §4.1
Replace the `Ready --> Backoff` edge with:
`Ready --> Backoff: supervision timeout / disconnect / 45 s without a frame other than LINK_HELLO (10 s while a hop ack is outstanding)`

### 08-stability.md §8.1, Liveness, after "other than `LINK_HELLO` (tune)."
"While a hop ack is outstanding the limit is 10 s, counted from the end of the oldest unacknowledged write or the last
inbound frame other than `LINK_HELLO`, whichever is later. A fragmented packet counts from its last fragment;
handshakes and broadcasts do not count. A `LINK_ACK` ends the wait for its packet and for every packet written before
it on that link."
