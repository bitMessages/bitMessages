# protocol area notes

## Decisions
- 2026-12-04: Message 3 is repeated until a transport packet of the responder opens; the restart rule of ADR-030 is
  removed. Decided 2026-12-08: `docs/architecture/adr/030-amendment-message-3-confirmation.md`.
- Delivered: the only path is `Inbox.receive` → `DeliveryEvent.Acked` → `DeliveryReducer.acked` → `markDelivered`.
- 2026-12-08 (P2): owed acks go out again on two triggers: a new session (`peerReachable`) and a Ready link gone
  that carried a DELIVERY_ACK without a hop ack (all owed acks of that peer from `pending_ack`). The row is still
  deleted only on the hop ack (ADR-028). No transport or mesh change needed: `SessionSendResult.Sent.link` says where
  each ack went. After review: `Inbox.linksChanged()` on every emission of `links` compares the in-flight entries with
  the whole Ready set (`readyLinks()`, the value the mesh picks from); a `Sent` on a link no longer Ready resends at
  once; each recorded ack is checked again after 5 s, because `links` is conflated. This also bounds `acksInFlight`.
- 2026-12-08 (P2): an ack refused by the session layer is counted per reason (`InboxCounters.acksNotSentBackpressure`,
  `acksNotSentNoRoute`, `acksNotSentNoSession`) and not retried before M3. NoRoute and NoSession follow every ordinary
  loss of the last link, so only Backpressure is a signal on its own in a device run (re-review finding 7).
- 2026-12-08 (P2): `SimNode` derives the identity keys from the seed (test code). A sim seed now reproduces a run.
- 2026-12-08 (P2): the Timeline is kept in time order (insert after every entry of the same or an earlier time).
  Link steps come from `LinkManager.linkUps` with their own `atMs`: `<atMs>:<Phase>/<role>/L<link id>`;
  LinkUpPhase.Ready is `LinkReady` (the old `LinkUp` is the link entering the Ready set and stays).
- 2026-12-09 (P3, ADR-031 item 3): `DeliveryState.linkAcks` counts, per link, hop-ack timeouts of packets written
  to a link from which no hop ack at all has arrived (any hop ack on the link, any packet or epoch, stops the
  count). The last 32 links are kept; the maximum and the count of links that ended with such timeouts and no hop
  ack cover the whole run. Stats: `noHopAckTimeoutsOpen`, `noHopAckTimeoutsMax`, `noHopAckLinksEnded`. Counting
  only; `DeliveryEvent.HopAcked` now carries the link.
- 2026-12-09 (P3): two more counters for N of check C. Timeouts in a row since the link's last hop ack
  (`hopAckTimeoutsInARowOpen`, `hopAckTimeoutsInARowMax`): the link that worked and then stopped. Write-to-hop-ack
  latency of every hop-acked packet, also one whose attempt the timeout requeued (`hopAckLatencyMaxMs`,
  `hopAckLatencyUnder1s`, `hopAckLatency1to5s`, `hopAckLatency5to10s`, `hopAckLatencyOver10s`). Write times of the
  last 512 packets without a hop ack are kept. The times are read with the monotonic clock when `DefaultMessaging`
  collects `mesh.written` and `mesh.hopAcks`, so they include a few ms of collection delay.
- 2026-12-09 (P3 review): `LinkAckStats.recent` is ordered by last update. When full it evicts, least recently
  updated first: an ended link, then a live link with no timeout run open, then any link. A long-lived link in a run
  of timeouts survives newer healthy links. `hopAckLatencyUnmeasured` counts the samples the buckets miss: write
  times evicted before their hop ack (the slowest acks under sustained load) and hop acks collected before their
  Written.
- Race: `mesh.written` and `mesh.hopAcks` are collected by two coroutines, so a HopAcked can reach the delivery
  engine before its Written. Delivery is correct in either order. The latency keeps the last 64 such hop acks
  (`HopAckLatency.ackedEarly`); their Written then counts as unmeasured and leaves no write time. The fix at the
  source (stamping the time in the mesh's `onWritten`) is in the radio area; not requested.
- Limit: the "Open" values (`noHopAckTimeoutsOpen`, `hopAckTimeoutsInARowOpen`) look at kept links not yet ended.
  A link whose loss was never reported to the delivery engine (the conflated `links` flow: {} → {L1} → {} can
  reach the collector as nothing) stays open until it is evicted (it must be the least recently updated, and no
  ended link left to evict first). Its value can overstate "Open" for that long; the "Max" values are not affected.
- 2026-12-12 (M3 1.3): every announce we send has its own `announceSeq` (ADR-033 §2 read literally), also the 15 s
  ones. Receivers drop an equal sequence as a duplicate, so a peer that went and came back would never see us join
  again, and a lost first announce would be repaired only by ANNOUNCE_REQUEST. It costs one `setting` write
  (`announce_seq`) per announce, and none without a Ready link.
- 2026-12-12 (M3 1.3): `LiveStream` counts a peer in the area when a Ready link names it and a verified announce (or
  live message) of it came while it has one, until 10 s after the last link closed (`LiveFeed.LEFT_AFTER_MS`). The link hint is not authenticated: the count is a display value.
- 2026-12-12 (M3 1.3): `isKnownPeer` = the user sent a message in the private chat (`KnownPeers`). Contacts and
  verified keys have no storage yet. It reads `ChatDao.peersUserWroteTo()` (a mark on the chat) at start, so deleting
  the messages does not forget the peer. Announce pins live in memory only: the `PeerId` is a hash of the keys.
- 2026-12-13: a missed DELIVERY_ACK (30 s, with a path) waits 5 s, 15 s, 60 s, then 5 min before the resend
  (`Delivery.ackTimeouts`; a reachability change or a new session starts it again). After one, the entry is `overdue`
  until acked: overdue entries share 4 of the 16 window slots per peer, so they cannot keep newer texts out. A timeout
  without a path counts for nothing. Those 4 slots go to the overdue entries with the fewest attempts: in enqueue order,
  8 entries never acked and a reconnect every minute starved a text that had missed one ack (review 2026-12-13).
  First attempts use the full window and `overdue` is in memory only, so entries never acked delay a new text once when
  they are new and again after every app start: about 30 s for each 16 of them (31 s for 16, 61 s for 32, 122 s for 64).
  M4 should store the mark. "Retry now" does not exist yet (M4):
  it must clear `held` and `ackTimeouts`, not `overdue`.
- 2026-12-13 (docs/drafts/adr-035-amendment-unknown-reactions.md): the decoder skips a reaction entry this build does
  not know (1..64 B of valid UTF-8); the rest of the set is applied and the event acked. Only broken structure is
  Malformed. The skipped text is never stored or logged, only counted. Rule for new payloads: never answer "I do not
  know this value" with Malformed, it makes an older build block a newer one's event.

- 2026-12-15 (M3 3.5): sessions follow `PeerDirectory.reachability` (today `LinkPeerDirectory`: Nearby with a Ready
  link, OutOfRange without), not the last link. Over hops a handshake starts only on a send (or `doubt` after a missed
  DELIVERY_ACK, at most once per minute, never for a peer with a link). Message 1 again at 3, 6, 12 s; a repeat gets
  the stored message 2 (2 s apart). Draft: `docs/drafts/adr-030-amendment-2-sessions-over-hops.md`.
- 2026-12-15: handshake answers (ADR-030 amendment, Ruslan): `AnswerCap` 16, then 8/s for the phone; 4, then 2/s per
  ingress link; relayed requests leave 8 to direct neighbours; checked before Noise work and before an entry. Answers
  go only on the ingress link through `LinkSender`; until `MeshRouter.sendDirected(..., via)` exists, an answer to a
  relayed request is dropped. At most 256 strangers in `sessions`; idle ones make room, established ones never.
- 2026-12-15: `Messaging.nearby` = established and a Ready link to the peer. A session the directory does not show ends
  3 min after it was made, whatever its traffic (review 3.2, finding 3).

## Pitfalls
- A READ has no timer and no sender to repeat it: whatever is sealed in a session the peer gave up must go again when the
  new session is established (`Inbox.sessionEstablished` drops the in-flight entries of other epochs). One phone can
  reset its session while the other keeps the link and the old keys (2026-12-13, found by the radio branch's timing).
- CryptoKit signs Ed25519 with randomness: a known-answer test can compare signature bytes only on the JVM. Verify the
  known signature and a fresh one instead.
- `chatSummaries().last_mine` is true for a chat without messages (a NULL sender from the outer join). Check `last_at`.
- Nothing on the mesh side may wait for the app's Live collector: a wait there fills the router's 64 broadcasts, then
  the 256 inbound frames, and stops the link readers with their hop acks and silence timers. `LiveQueue` is the place
  where Live waits (256 texts, 32 per sender; area changes merged past 256).
- A phone that starts third in `SimAir` may link only to the first one: put the phone under test in the middle.
- A failed Noise read ends the handshake object. Read a message that may be forged on `NoiseXxHandshake.copy()`.
- `TransportCipher.open` checks the nonce before the tag: `Replay` from one session says nothing about the others.
- Message 1 proves nothing. It must not end, replace or delay a handshake or a timer. A message 2 that decrypts proves
  nothing either before the ADR-029 check: anyone can answer a message 1.
- A link can change with no report of a loss, and the peer may have restarted (iPhone as peripheral). Never continue
  an unconfirmed handshake on the new link.
- Remove a pending answer when its message 3 completes it. Completing it twice repeats the keys from nonce 0.
- The two sides can end on different sessions when both initiate. Run
  `SessionConfirmationTest.bothSidesAlwaysEndOnOneSession` with more `ROUNDS` after a change to the handshake rules.
- "cannot reuse nonce" from BouncyCastle in a test with two peers in one process is not nonce reuse: the JVM provider
  shares one cipher, and one peer tried to open with that key and nonce just before the other sealed with it. Real reuse
  fails the test with "a key and nonce sealed twice" (`FakeMesh.checkNonce`).
- `FakeMesh.drop` on both sides also loses the packets of `assertWorks`.
- First contact makes two links (both phones connect as central); one closes as a duplicate while the session
  stays. Anything written to it and not hop-acked is lost with no session event. With 60 ms writes this hit the
  DELIVERY_ACK in 183-228 of each 600 seeds (seeds 1-1800, Delivered at ~31 s); in ~16 % of runs it also left the
  `pending_ack` row after Delivered (only the LINK_ACK was lost). `FirstContactAckTest` guards it.
- A `session.send` suspends for the session owner: a link drop handled meanwhile finds nothing in flight. Check the
  returned link against the Ready set right after it, with no suspension before the entry is recorded. Link ids are
  a counter and never return.
- `LinkManager.links` is a conflated StateFlow: {} → {L1} → {} can reach a collector as nothing. Never rely on the
  difference of two samples alone to see every link loss.
- Identity keys from `vault.createIdentity()` are random on every run even with a fixed sim seed. The PeerIds decide
  the duplicate link and who initiates, so a seeded sim with random keys is flaky. Use `SimNode`'s seeded keys.
- A fake session layer in a test must refuse a link that is not Ready (as the mesh does), or the Inbox's resend on a
  gone link loops (seen as an OutOfMemoryError).
- `linkUps` replays its last 64: collect it with the `atMs` of the event, never the time of collection.
- A working link nearly always has a hop ack within the first second: the session confirmation (ADR-030) is a
  transport packet the peer opens and hop-acks. So the ADR-031 counter stays 0 on a link that worked once and
  then stopped taking frames; it sees only links that never took one (the D6 pattern). In a sim test, make the
  peer refuse to open before the link comes up, not after.

- To check that the runtime calls the link manager, pass `SimNode(wrapLinks = ...)` and wrap the real link manager
  with `object : LinkManager by real`. The wrapper is made again on every `start()`, so a test can also check that
  a restart talks to the new link manager (`DebugToolsTest`).

- A test that restarts a `SessionManager` needs the shared-cipher workaround on the new one too
  (`clearSharedCipherAfterFailedOpens`); without it a run dies on "cannot reuse nonce" and the test hangs in wall time.
- A confirmation must not take from the claimed sender's own limit: messages 1 made up in a peer's name would hold
  back the real peer's session.
- Never `git checkout` a file inside a long background command: it ran after later edits and reverted them.

## Open items
- When a duplicate link closes, one phone can see no Ready link for some ms. It resets its session, the other one keeps
  it, and messages wait up to 5 s for the fallback (simulation, also before this task). Reproduced with fixed keys:
  `TwoNodeSimTest.aDuplicateLinkClosedBeforeItsReplacementIsReadyKeepsTheSession` (seed 11, `@Ignore`d; about 18 of
  60 seeds on a reconnect). The link manager closes the losing duplicate while the winner is GattReady, not Ready.
