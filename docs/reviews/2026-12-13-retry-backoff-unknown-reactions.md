# Review: ack backoff, window share, unknown reactions, known peers (2026-12-13)

- Branch `worktree-agent-a2b597016b5909124`, head `fc17983`; base `main` at `a204196` (already merged in).
- Commits: 08f38af, 0ca2971, 367edcf + b2cfbcd, fc17983.
- Accepted before this review: a text right behind 16 first attempts that are never acked waits once, up to 30 s.
- The engineer's report was not given to me. I checked the claims in the commits, the notes and the ADR draft.

## Verdict: merge after fixes

**Finding 1 must be fixed.** The other findings can follow. The reaction decoder, the known peers and the two stats
sims are good to merge as they are.

## Findings

### 1. Major: a text that missed one ack can starve behind older entries that are never acked
`core/messaging/.../delivery/DeliveryReducer.kt:543-561` (`settle`)

The 4 overdue slots always go to the oldest overdue entries. Every reconnect or new session also resets all backoffs to
5 s and releases all held entries (line 537). So the same old entries take the 4 slots again and again, and a younger
overdue text gets no turn, although the peer would ack it.

Evidence: a temporary probe ran the real reducer with virtual time. N older entries are never acked. One ordinary text
loses its first attempt after the hop ack; its second attempt would be acked after 1 s. Runs stopped after 2 h. The
text was enqueued at every 10 s offset between reconnects.

| Reconnect every | N | `main` | This branch |
|---|---|---|---|
| 300 s | 8 | at most 31 s | at most 212 s |
| 300 s | 12 | at most 31 s | at most 5 075 s |
| 300 s | 16 or more | never | never |
| 120 s or 60 s | 4 | at most 31 s | at most 66 s |
| 120 s or 60 s | 8 or 12 | at most 31 s | **never** |
| 120 s or 60 s | 16 or more | never | never |

- For 8 to 12 such entries this is a **regression**. For 16 or more `main` is also blocked.
- Without reconnects, N = 32 delays the text by 398 s, and with N = 64 it was not delivered in 6 h.
- How likely: it needs several entries one peer never acks, and a text that peer hop-acked but did not store (for
  example, killed before its commit). Builds of today make no such entries for each other. A build that answers
  Malformed to a newer payload does, and entries do not expire before M4, so they collect.
- The existing sim does not show it: its ordinary texts are all acked at the first attempt.

Possible fix, tried in the scratch worktree: give the free overdue slots to the eligible entries with the fewest
`attempts`, then enqueue order. The text then arrived within 67 s in every 300 s and 120 s case above, and all host
tests of the module passed.

Test: in `DeliveryReducerTest`, 8 overdue entries that are never acked plus a younger overdue text, with a reachability
change every 120 s. The text must get a Transmit within a few minutes.

### 2. Minor: the wait behind first attempts grows with their number, and comes back at every start
`DeliveryReducer.kt`, `restored` and `settle`; `docs/areas/protocol.md` (note of 2026-12-13)

The accepted wait is for 16 entries. `overdue` is in memory only, so after an app start all never-acked entries are
first attempts again. A new text behind them arrived after 31 s (16), 61 s (32) and 122 s (64) in the probe. The note
says "up to 30 s once (and once after a restart)", which is true only up to 16. Correct the note, or store the mark with M4.

Test: restore 32 entries that are never acked, enqueue a text, check its first Transmit time.

### 3. Minor: no test for a held early set with an unknown emoji
`core/messaging/.../inbox/Inbox.kt:266-279`

By reading it is correct: `hold` gets the already filtered set, with the same version rule. No test covers it.

Test: in `InboxTest`, a set `["👍", "unknown"]` for a message not here yet is acked; after the message comes only 👍 is
stored. A later all-unknown set with a higher version, also held, leaves nothing.

### 4. Minor: the window share is not in the architecture documents (lead)
`08-stability.md` §8.2 "Retries" and ADR-028 do not name the 4-of-16 share, the `overdue` mark, or the reset on a new
session. ADR-035 §1 needs the text from the draft. Do this with the merge.

## Answers

**1. Backoff: correct.**
- The steps are 5 s, 15 s, 60 s, then 5 min, per entry. They reset only on a reachability change or a new session.
- A timeout without a path counts for nothing; the entry goes when the path returns.
- No entry is held without a running retry timer. Delivery and delete cancel all three timers. A restart starts clean.
- An ack that is only late is taken in any status and ends the entry at once. With every ack 35 s late, 500 of 500 texts
  were delivered with one attempt each. The bubble shows Queued during the wait, never Failed.

**2. Window share.**
- Starvation: yes, finding 1. Texts that never missed an ack are not starved.
- Order: first attempts always left in the sender's order, also with 5 % and 30 % lost acks. A resent text can arrive after
  newer ones, as before (no head-of-line blocking).
- Backlog of 500 after a reconnect, acks after 1 s: 32 s without loss, so the full window is used. With 5 % lost acks,
  450 texts took 69 s and the last one 138 s; nothing was left over.
- The 100-text burst sims pass. The M2 bursts on the phones were not run here.

**3. Unknown emoji: correct.**
- Unknown entries are skipped, the rest is applied and acked, and a resend is acked again but not applied.
- An all-unknown set with a higher version clears the older one; a lower version does not.
- Entries of 0 B or over 64 B, bad UTF-8, repeats, over 8 entries, and cut or left-over bytes stay Malformed, not acked.
- The skipped text does not leave the decoder: only its count does. It is not in the stored set, an error text or a log.

**4. Known peers: no harmful window.**
- The marks are loaded just after the start, next to `links.start()`. The gate's answer only protects a sender from
  eviction when the broadcast seen-set is full, and that set is empty at that moment.
- The set is an immutable snapshot with atomic updates. A send during the load is not lost.
- The mark is written in the same transaction as the message, and the migration fills it from stored own rows.
- It survives deleting all own messages. No query deletes a private chat row. If one comes, it would forget the peer.

**5. Stats sims: both still prove their names.** B's live texts keep the link open without any hop ack to A, and each test
now checks that the timeouts were all on one link. That is stricter than before. They passed in every full run here.

## Runs

| Check | Result |
|---|---|
| `:core:messaging:testAndroidHostTest`, forced, no build cache | 150 run, 0 failed, 1 skipped; 2 of them are my probes |
| 16 events never acked (existing sim) | first text 30.3 s, later ones at most 0.4 s, 260 packets in 1 h |
| Ownership, `protocol-engineer` against `main` | no file outside the area |
| iOS compile and tests, other modules, phones | not run |

Mutants, all 8 **killed**: overdue slots in use not counted; reconnect clears `overdue`; reconnect keeps the backoff step;
a timeout without a path counts; no 64 B bound; repeats checked only among known emoji; an all-unknown set is
Malformed; the slot of a timed-out entry is not reused.

The scratch worktrees are removed. The probe is not in the repository.
