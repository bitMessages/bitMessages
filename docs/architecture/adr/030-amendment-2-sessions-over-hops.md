# ADR-030 amendment 2: sessions over hops, bounds on handshake work

Status: **Decided** by the developer (2026-12-13 and 2026-12-15, M3 step 3.5). Simulated only, not device-verified · makes "Handshakes over several hops" of ADR-030 precise · no wire change

1. **Message 1** goes out again 3, 6 and 12 s after the first time, the same bytes. It stops at message 2, at the 20 s
   deadline, or when the attempt is replaced. Every repeat and retry time (message 1, message 3, the retry after a
   failure, the 5 s fallback) is spread by up to 25 % each way from `RandomBytes`, so that phones that start together
   do not resend in step.
2. **A repeated message 1** gets the stored message 2, the same bytes, at most once per 2 s: a replay costs no
   cryptography and at most 10 packets. A repeat that comes after its handshake completed is ignored for 20 s.
3. **Who may cost us work** (Ruslan's amendment of 2026-12-13 in ADR-030). Everything a stranger can make us send (a
   message 2, the stored one again, a session confirmation) is under one cap for the phone: 16 at once, then 8 per s.
   It is checked before any Noise work and before an entry is made. Each ingress link has two shares (4 at once, then 2 per
   s, each): one for the requests it relays and one for its neighbor's own, so a stranger far away cannot use up an
   honest relay's own handshake, and relayed requests leave 8 of the cap to direct neighbors ("direct" = hops 0 and the `PeerId` of the link's
   hello). The answer goes only to the link the request came in on; if that link is gone, it is dropped. A claimed
   sender also has its own limit for new messages 1 (4 at once, then 1 per 5 s), as an extra only. Messages 2 and 3
   that cost cryptography: 8 at once, then 2 per s per sender (relayed: per sender and ingress link, so junk in a name on one link does not hold back its packets on another); 16, then 4 per s per link; 32, then 8 per s per route.
   Over the limit = dropped and counted (`handshakesLimited`).
4. **Entries.** At most 256 peers that are strangers: no link, not written to by the user. A new one takes the
   place of the oldest without a session or a pending handshake; if there is none, it is refused. Messages 2, 3 and
   transport packets never make an entry.
5. **When a session ends** (Ruslan, 2026-12-15). Out of range means no path at all, never just "no link". Until the mesh
   has its directory (M3 step 3.4) a peer counts as reachable over relays for 3 minutes after its last authenticated
   packet: one that opened in its session, or the handshake that made it. A claimed sender alone never counts. So a
   session ends when neither a Ready link nor the directory shows the peer and nothing of it opened for 3 minutes. The
   loss of the last link ends a handshake that has no session yet (ADR-029), not a session. The one-hop directory names
   only peers with a Ready link: it cannot tell "no path" from a path over relays. A session is never "nearby": that
   comes only from a Ready link to the peer.
6. **When a handshake starts.** With a Ready link: as before (the lower `PeerId` at once, the other after 5 s). A link
   that comes back after the peer sent nothing that opened since its last link went: a handshake beside the session (the
   peer may have restarted). Over hops only: when there is something to send, at once from either side, to any peer
   the directory does not call out of range (or heard within the 3 minutes); the yield rule of §4.2 decides.
   Keys whose message 3 was never confirmed stay, to open only, after a timeout or a newer attempt, for 60 s from
   then (set once, never moved by a packet), then they are zeroed. One set per peer (a newer one takes its place), 64 in all, the oldest first; a packet that opens under them within that time
   makes them the session, and a new handshake follows to make sure.
7. **A peer that lost our session without our knowledge** (it restarted behind relays, or lost us while we still heard
   it) cannot tell us: an unreadable packet changes nothing. So a missed DELIVERY_ACK from a peer without a link of its
   own starts a handshake beside the session, at most once per minute. The session stays in use until it completes.

8. **What we owe over relays** (the developer, 2026-12-15). The peer's own hop ack of a DELIVERY_ACK or READ we sent
   over relays never reaches us: the relay acks with epoch 0 and keeps the next hop's ack. So an owed DELIVERY_ACK or READ
   **counts as done after its two resends** (30 s apart, `Inbox.UNCONFIRMED_RESENDS`), and its `pending_ack` row or read
   mark is removed. Required condition: **recovery comes from the sender's side.** A message still at Sent goes back to
   Queued after its 30 s end-to-end timeout and is sent again with the same `messageId`. The receiver answers a duplicate
   with a fresh DELIVERY_ACK, also when the owed record is gone, and stores nothing twice. READ is already cumulative
   (`readUpTo`, 05 §5.5), so the next READ or any `readUpTo` covers the ones that were lost. There is no wire change and
   no migration.
   **A READ given up** (the developer, 2026-12-15) is not lost. It stays owed without timers and goes once more at the
   next new session with that peer, never on a path change. Limits: at most one owed "read up to X" per peer, the
   newest, which replaces an older one; it is dropped 7 days after the `received_at` of the message it names (or when
   that message is gone), which survives a restart; the emergency wipe erases it. So a last message that was read does
   reach Read in the end, without steady traffic. Known limit: the "given up" state is held in memory, so after a
   restart the mark goes once more at the first session with its two resends, at most three sends per restart. Keeping
   that state would need a schema change, and is not worth one.
   Because the 7 days count from the arrival, a message first read more than 7 days after it arrived owes no READ: the
   sender keeps seeing Delivered.

Limit: a neighbor that floods can delay the sessions of honest phones reached through it (its link's share), and messages 1
in the name of one distant peer, faster than 1 per 5 s, keep that peer's new handshakes out while they go on. Neither
touches an established session or a direct neighbor on another link.

Until the mesh can send on one given link (`MeshRouter.sendDirected(..., via)`, radio), an answer to a relayed request
is dropped; answers to direct neighbors go as before. `SessionManager`'s default `LinkSender` is the one place to change.
