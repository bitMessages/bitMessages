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
   write may wait 8 to 10.5 s for readiness.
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
- A write that never ends is not this rule's case: the radio's own budgets (8 s and 10.5 s) end it.
