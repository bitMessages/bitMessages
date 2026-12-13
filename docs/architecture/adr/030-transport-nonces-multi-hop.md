# ADR-030: Noise transport over multi-hop paths: explicit nonce, sliding replay window

Status: **Decided** by the developer (2026-12-13; proposed 2026-12-01) · makes the transport part of
[ADR-004](004-noise-xx.md) precise for relayed paths

## Context
From M3 a private message may travel over several hops and several links, and a relay floods it (ADR-020).
On that path packets are lost, duplicated (two relays, a retransmit) and reordered (two routes, a slower hop).
Noise's default transport uses implicit nonces: each side counts messages, and the receiver must see them in
order and without gaps. That only works over one reliable, ordered channel, such as a single L2CAP link. One lost
or reordered packet on a mesh path would desynchronize the counter and break the session until a new handshake.
The M2 code already carries an explicit nonce (`TransportCipher`, §5.5); this ADR fixes its rules before relays
exist.

## Options
| Option | Pros | Cons |
|---|---|---|
| A. Explicit 8-byte nonce in every NOISE_TRANSPORT packet, sliding replay window of 1 024 per session (chosen) | survives loss, duplicates and reorder; one session per peer, independent of links and routes | 8 bytes per packet; a packet older than the window is refused |
| B. Implicit nonces, one session per link | standard Noise; no window | breaks on the first loss on a multi-hop path; a relayed message has no single link |
| C. Implicit nonces plus resynchronization | small packets | a resync protocol of our own; still fails under reorder |
| D. A fresh handshake per message | no nonce state | 3 extra packets per message on a slow mesh |

## Decision
A.

**On the wire.** NOISE_TRANSPORT payload = `nonce(8, big-endian) ‖ ciphertext ‖ tag(16)`. The ChaCha20-Poly1305
nonce is the Noise encoding of the same counter (32 zero bits, then 64-bit little-endian). Associated data is
empty, as in Noise transport messages. The mesh header (sender, recipient, TTL) is not authenticated by the AEAD;
a forged sender fails anyway because the receiver opens with the session of the claimed sender.

**Sender.** One counter per session and direction, starting at 0, +1 per sealed message, never reused: the
session lives in memory only (ADR-004), so a restart means a new handshake with new keys. A retransmission is
a new seal with a new nonce (and a new `packetId`); the `messageId` inside stays the same.

**Receiver.** One window per session: the highest nonce opened so far and a 1 024-bit map below it.
| Packet | Result |
|---|---|
| nonce above the highest | open; on success it becomes the highest, the window slides |
| inside the window, not seen | open (late or reordered) |
| inside the window, seen | `Replay`: dropped, counter `replays`; nothing else happens |
| older than highest − 1 023 | `Replay` (too old): dropped |
| tag does not verify | `Invalid`: dropped; the nonce is not marked, so a forged copy cannot block the real one |

A nonce is marked only after the tag verified. A lost packet is a gap that stays open while the window covers
it. A packet dropped as too old is a loss for the app: the Outbox sends the message again with a new nonce, and
the receiver's `messageId` dedup keeps it exactly once (ADR-009).

**Sessions.** One session per peer, not per link: any link or route may carry its packets, and a link change
does not touch it (since M2 only a peer with no Ready link starts over; M3 replaces that with the peer
directory). Rekey after 2^20 messages or 24 h; the previous receive keys are kept for 60 s for packets already
on the way (§4.2).

**A message that does not open.** It is dropped with no state change, with no exception (amended
2026-12-08: the restart rule is removed, see [the amendment](030-amendment-message-3-confirmation.md)).

**Handshakes over several hops.** Each message of the handshake is a directed packet like any other and may be
lost:
- the initiator sends message 1 again after 3 s, 6 s and 12 s while message 2 has not come (same ephemeral key,
  so a late message 2 still matches);
- the responder answers a repeated message 1 of the same handshake (same ephemeral key) with its stored message
  2 instead of a new handshake;
- message 3 is repeated until the responder's first transport packet opens
  ([amendment](030-amendment-message-3-confirmation.md));
- the whole attempt has a deadline of 20 s (§4.2), after which it fails and backs off 5, 15, 60 s;
- an established session stays in use until a new handshake finishes and passes the ADR-029 check; a message 1
  (also a replayed one) never replaces it.

**What a relay sees, and replay.** A relay reads the whole mesh header in plaintext: packet type, TTL and hops, flags,
the sender's clock time, `packetId`, sender, recipient and length. So it learns who writes to whom, when and how
often, and because a `PeerId` is stable (ADR-018) it can connect that over time. It does not see the text, the
`messageId`, receipts, reactions or typing: they are inside Noise, and padding to 256, 512 or 1 024 B hides the
exact length. A handshake packet shows that two peers start a session, but not their static keys. Directed packets
are not signed, so a relay can also drop, delay, copy or change them. Replay is stopped in layers. The seen-set on
`(sender, packetId)` drops plain copies for 15 min at every phone, and a packet more than 15 min off the local clock is
dropped; a relay can get past both by writing a new `packetId` or time, which costs the mesh traffic but nothing
else. The recipient then refuses the copy by its Noise nonce (the window above), and a changed ciphertext does not
open. A replayed message 1 never replaces a session, and the stable `messageId` inside keeps a message that was sealed
again by its sender exactly once in the chat. Signed broadcasts cannot get a new `packetId` or time; their seen-set
lasts 30 min, longer than the clock window. The traffic a relay can cause is limited per neighbor and per sender (M3 phase 3).

**Window size.** 1 024 covers the reorder depth of a 7-hop mesh at the M3 rates (a few messages per second per
peer); the device runs of M3 check it with counter `replays` (too old).

## Consequences
- Nothing to change in the M2 wire format; the window and the rules are in `TransportCipher` and its tests (loss,
  reorder, duplicate, forged copy).
- An L2CAP link (M7) still carries the same explicit-nonce packets: one format on every bearer.
- CipherState is never stored: no nonce can repeat after a crash.

## Amendment (2026-12-13, the developer): limits on handshake answers
The sender of a handshake packet is not authenticated, and a modified phone can use a new name in every message 1. A
limit per sender therefore does not bound anything by itself.
- **Global cap:** the whole phone sends at most a fixed number of handshake answers per second, a repeated message 2 included.
  It is checked before any Noise work and before a session entry is made. Above it the request is dropped and counted.
- **One link:** an answer goes only to the link the request came in on, never to every link. If that link is gone, there is
  no answer, and the initiator's next message 1 gets one.
- **Shares:** each link gets only a part of the cap, and a part is kept for direct neighbors, so one flooding neighbor
  cannot lock the others out. A neighbor that floods can still delay sessions of honest phones that are reached through it.
