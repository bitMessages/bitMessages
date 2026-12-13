# ADR-030 amendment 2 (draft): sessions over hops, bounds on handshake work

Status: **Draft** (2026-12-13, M3 step 3.5) · makes "Handshakes over several hops" of ADR-030 precise · no wire change

1. **Message 1** goes out again 3, 6 and 12 s after the first time, the same bytes. It stops at message 2, at the 20 s
   deadline, or when the attempt is replaced.
2. **A repeated message 1** gets the stored message 2, the same bytes, at most once per 2 s: a replay costs no
   cryptography and at most 10 packets. A repeat that comes after its handshake completed is ignored for 20 s.
3. **Who may cost us work.** The sender field is not authenticated. New messages 1: 4 at once, then 1 per 5 s for each
   claimed sender; 16 at once, then 1 per s in total. Messages 2 and 3 that fit a pending handshake: 8 at once, then
   2 per s per sender; 32 at once, then 8 per s in total. The total exists three times, so that one group cannot use up
   another's: packets that came straight over the sender's own link, relayed packets in the name of a peer with a
   session or that the user wrote to, and relayed packets of everyone else. Over the limit = dropped, with a counter.
4. **Entries.** At most 256 peers that are strangers: no link, not written to by the user. A new one takes the
   place of the oldest without a session or a pending handshake; if there is none, it is refused. Messages 2, 3 and
   transport packets never make an entry.
5. **When a session ends.** When the peer directory says that the peer is out of range, not when its last link goes.
   A session with a peer that the directory never reported ends after 3 minutes without a packet that opens.
6. **When a handshake starts.** With a Ready link: as before (the lower `PeerId` at once, the other after 5 s). With a
   path over hops only: when there is something to send, at once from either side; the yield rule of §4.2 decides.
7. **A peer that lost our session without our knowledge** (it restarted behind relays, or lost us while we still heard
   it) cannot tell us: an unreadable packet changes nothing. So a missed DELIVERY_ACK from a peer without a link of its
   own starts a handshake beside the session, at most once per minute. The session stays in use until it completes.

Limit: someone who sends messages 1 in the name of one distant peer, faster than 1 per 5 s, can keep that peer's new
handshakes out while they go on. They cannot touch an established session or a peer with a direct link.
