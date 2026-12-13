# Review: PR #5 "Chat: replies, reactions, delete for everyone, typing and read receipts between phones"

- Date: 2026-12-11. Reviewer: `reviewer` (read-only; nothing posted on GitHub).
- Code: `feat/chat-protocol-extensions`, **verdict against 8c9f684**: 2baf87e rebased onto origin/main f38d6ff,
  34 commits.
- Tests and mutants ran at 2baf87e. `git diff 2baf87e 8c9f684` contains only what f38d6ff brings (LICENSE,
  `domain/live/Live.kt` and its test, a milestones line) and +11 lines in the ADR draft. `git range-diff` shows
  the 33 commits unchanged, so the results hold for 8c9f684.
- Scratch copy: detached worktree at 2baf87e, removed after the run. The main checkout was not touched.

## Verdict

**Fix first.** The protocol and crypto parts are sound. Capabilities ride inside the Noise-authenticated
handshake payload, and the decoders are bounded and total. Delete authorization holds and is killed by a mutant
test. The inner codes are fine. Two things block the merge:

- **B1:** the storage strategy (in-place schema vs SQLDelight migrations) clashes with the Live branch. Whichever
  of the two merges second breaks phone upgrades.
- **M1:** the reaction emoji filter accepts words and invisible or bidi-control characters, against the ADR's own
  rule.

Every other finding can be fixed after the merge, or by the ADR text, except **M2**. Its ADR wording must be
fixed before the ADR is accepted.

## Explicit answers

**ADR number: 035.** 032 and 033 are taken, and 034 is promised to the Wi-Fi Aware draft. No branch,
worktree or doc refers to 034-039 today (`git grep` over all refs and the agent worktrees). The draft already
says "035 or later". Give it 035 when the lead moves it into `docs/architecture/adr/`.

**Inner codes: confirm 0x03 READ, 0x04 REACTIONS, 0x09 DELETE, 0x0A TYPING.** Reasons:
- §5.5 assigns 0x03 READ_RECEIPT and 0x04 REACTION to these same features. Only their payloads change. No build
  ever sent or decoded them: base `InnerPayload.decode` falls through to `malformed("inner code")` for anything
  but 0x01 and 0x02. M1 raw mode is gone (ADR-027).
- No branch uses them as inner codes. The 0x03 in the radio 1.2 branch (agent-af965a34c8204a2fd) is a packet
  type (LIVE_MESSAGE), and 0x06 there is a link control frame. Both are separate number spaces from inner codes,
  which live inside the Noise plaintext. The Live app branch (agent-ad6ff3bd3b223b3da) defines no inner codes.
- An older peer never sees the new payloads: they are gated on capability bits (mutants K4-K6 below). If one did
  reach an M2 peer, it would be dropped as malformed, not misread.
- Moving them to 0x0B and 0x0C would orphan 0x03 and 0x04 and spend two of the seven free codes. §5.5 would
  still need editing.
- 0x09 and 0x0A are the first two codes of the reserved free range 0x09-0x0F, as the reservation intends.
- Condition: the ADR must amend the §5.5 rows themselves. Rename them READ (readUpTo) and REACTIONS (eventId,
  target, version, emoji list), drop "emoji index 0-5", and add DELETE and TYPING. After that, 0x0B-0x0F stay free.

## Test results (scratch copy, `testAndroidHostTest`)

| Module | Tests | Failed |
|---|---|---|
| core:messaging | 95 (1 skipped: the existing `@Ignore` in TwoNodeSimTest) | 0 |
| core:protocol | 44 | 0 |
| core:data | 3 | 0 |
| core:database | 18 | 0 |
| feature:chat | 72 | 0 |
| feature:tab:settings | 12 | 0 |

Extra checks the reviewer ran (scratch only, then deleted):
- **Schema upgrade:** the CREATE statements of every `.sq` at b0d0b48, plus `1.sqm`..`4.sqm` in order, were
  compared with the CREATE statements at 2baf87e. They match: `PRAGMA table_info`, `index_info` and
  `foreign_key_list` are identical for every table and index. The migrations are correct.
- **Fuzz:** 200 000 random payloads (1-300 B) with first byte 0x01, 0x02, 0x03, 0x04, 0x09 or 0x0A gave no
  exception.
- **Emoji probe:** see M1.

## Mutants

Each mutant was applied in the scratch copy, the narrowest tests were run, and the file was restored. The killing
test is read from the JUnit XML.

| # | Mutant | Result | Killed by |
|---|---|---|---|
| K1 | `applyPeerDelete`: drop the `row.sender == requester` check (**delete authorization**) | killed | MessageDaoTest.aPeersDeleteRemovesOnlyItsOwnMessagesAndKeepsThemFromComingBack |
| K2 | `applyPeerDelete`: drop the `row.peer_id == requester` chat check | **survived** | redundant today (see "checked and fine") |
| K3 | `deleteForEveryone`: accept non-own rows | killed | MessageDaoTest.deleteForEveryoneOnlyTakesThisPhonesOwnMessagesOfOneChat |
| K4 | `DeliveryEngine.encodeEvent`: drop the **capability gate** | killed | ChatExtensionsSimTest.aPhoneWithoutReactionsIsNotSentThemUntilItUpdates |
| K5 | `Inbox.owedRead`: drop the READ capability gate | killed | ChatExtensionsSimTest.aPhoneWithoutReadReceiptsIsNotSentAMark |
| K6 | `DefaultMessaging.setTyping`: drop the TYPING capability gate | **survived** | no test (m10) |
| K7 | `Inbox`: accept TYPING with `hops > 0` | **survived** | no test (m10) |
| K8 | `markRead`: ignore the **Read receipts setting** | killed | ChatRepositoryPrivacyTest.withReadReceiptsOffNoReceiptGoesAndAReadMessageShowsDelivered |
| K9 | `setTyping`: ignore the **Typing indicator setting** | killed | ChatRepositoryPrivacyTest.withTheTypingIndicatorOffNoTypingGoesAndThePeerTypingIsNotShown |
| K10 | show Read although the setting is off | killed | ChatRepositoryPrivacyTest.withReadReceiptsOffNoReceiptGoesAndAReadMessageShowsDelivered |
| K11 | `countInPrivateChat`: any chat | killed | MessageDaoTest.aPeersReactionsApplyOnlyToItsChatAndANewerVersionButAreAlwaysAcked |
| K12 | `insertIncoming`: ignore tombstones | killed | MessageDaoTest.aPeersDeleteRemoves… and deleteOnThisPhoneCancelsOwnSends… |
| K13 | `applyPeerReactions`: ignore the version | killed | MessageDaoTest.aPeersReactionsApplyOnlyToItsChat… |
| K14 | `deleteForEveryone`: do not tell delivery about the cancelled entries | killed | ChatExtensionsSimTest.aMessageDeletedForEveryoneIsNeverSentAgain… |

## Findings

### Change in 8c9f684 (ADR draft, +11 lines)

The draft now fixes the meaning of `message.reply_to`:
- nullable BLOB, added by `1.sqm`;
- the 16-byte message id, the same as TLV 0x05;
- looked up in the same chat only;
- no foreign key, never cleared;
- any change needs a migration and an amendment.

This is sound, and it matches the code (`messagesOfChat` joins on `q.chat_id = m.chat_id`). It settles the
column's meaning for the Live branch. It does **not** settle B1: "the Live area branch takes the same column
after this PR merges" still needs the Live branch to drop `reply_to` from its in-place `CREATE TABLE`. Its other
in-place changes still need a migration, or the whole project must stay in place. That decision belongs to the
lead.

### Blocker

**B1. Migrations here, in-place changes in the Live branch: merging both breaks the upgrade path**
- Where:
  - `core/database/src/commonMain/sqldelight/migrations/1.sqm:2` (`ALTER TABLE message ADD COLUMN reply_to BLOB`);
  - in the Live worktree: `Message.sq` (adds `reply_to` and `sender_name` inside `CREATE TABLE`, "M3 changed the
    schema in place ... (ADR-027)"), and the new `Live.sq` table `live_seen`.
- What is wrong: this PR starts numbered migrations (database version 1 to 5). The Live branch keeps the in-place
  rule of ADR-027. SQLDelight does not mix the two:
  - **Live first, then this PR.** Phones on the Live build have `reply_to` in a version-1 schema. On upgrade,
    `1.sqm` runs `ADD COLUMN reply_to` and fails ("duplicate column name"). The app cannot open its database.
  - **This PR first, then Live.** Phones at version 5 never get `sender_name`, `live_seen` or the Live chat rows,
    because nothing runs CREATE for an existing database. The first Live query fails with "no such column/table".
  - Either way, `Message.sq` conflicts textually: both branches add `reply_to`.
- Policy gap: ADR-027's cutoff ties the start of migrations to three safeguards, none of which this PR adds:
  - the kept schema `src/commonMain/sqldelight/databases/1.db` (the directory does not exist);
  - `verifyMigrations = true` in the convention plugin (build-logic is lead-only);
  - a CI verify task.
  - `Chat.sq` still says "The M1 schema changed in place".
- Decision for the lead, before either branch merges:
  - (a) **Keep in place** (no outside tester yet, as ADR-027 allows): drop the four `.sqm` files and reset the
    two phones.
  - (b) **Start migrations now:**
    - the lead adds `verifyMigrations` and `databases/1.db` from main;
    - the Live branch turns its in-place changes into `5.sqm` (`sender_name`, `live_seen`, chat kind LIVE) and
      reuses this PR's `reply_to`;
    - the two branches merge in a fixed order.
- Shared column: both branches use `message.reply_to` as "16-byte id of the quoted message". This PR's quote
  join is `q.chat_id = m.chat_id`, so a single column serves both.
- Test that shows it: a migration test that creates the Live branch's version-1 `message` table (with
  `reply_to`) and calls `AppDatabase.Schema.migrate(1, 5)`. It throws today.

### Major

**M1. `ReactionEmoji` accepts words, punctuation and invisible or bidi-control characters**
- Where: `core/messaging/.../inner/ReactionEmoji.kt:11-16`.
- What is wrong: the rule rejects only ASCII letters and digits, whitespace and ISO controls (Cc). The KDoc says
  "a word does not [fit], so a reaction chip never shows text a peer typed", but the code accepts much more.
- Evidence (probe test in the scratch copy). `isValid` is true for:
  - words: `да`, `привет`, `中文`;
  - ASCII symbols: `!!!`, `$$`, `<>`;
  - invisible or control characters: a bare U+FE0F, U+200B (zero width space), U+202E (RIGHT-TO-LEFT OVERRIDE);
  - a keycap with an ASCII letter inside: `1x⃣`.
- Effect: an authenticated peer can put any up-to-32-byte non-Latin word on your message. A U+202E chip can
  reverse the text drawn after it in the chip row.
- Fix direction:
  - accept only Unicode emoji: an allow-list of `Extended_Pictographic` and `Emoji_Presentation` code points,
    plus the joiners and modifiers (U+200D, U+FE0F, U+1F3FB-1F3FF, U+E0020-E007F tags, U+20E3, regional
    indicators);
  - reject Cf characters other than ZWJ and the tags.
  - `EmojiCatalog` gives a ready test set.
- Test: `assertFalse(ReactionEmoji.isValid("да"))`, the same for `"‮"`, `"​"` and `"!!!"`. Also a
  decode test that a REACTIONS payload carrying `привет` is Malformed.

**M2. ADR claim "M3 relays never carry it" for TYPING is not what the code does**
- Where:
  - ADR draft §7 and §9;
  - `DefaultMessaging.kt:379` (sender gate `peer !in nearby.value`);
  - `Inbox.kt:223` (receiver drops when `hops > 0`).
- What is wrong:
  - TYPING is inside the Noise ciphertext, so a relay cannot tell it apart and forwards it. Only the final
    receiver drops it.
  - The sender's only check is "nearby", which today means Established over a Ready link. Once M3 sessions run
    over relays, a reachable peer two hops away is in `nearby`, and every 10 s a start floods the corridor and
    then gets dropped.
  - Harmless on one hop today. Wrong as a recorded decision.
- Fix: gate the send on a direct link to the peer (the link manager's Ready set holds the peer's own link, not
  just a session), and change the ADR text to "never sent over a relay". Keep the `hops == 0` receive check.
- Test (M3 sim): A-R-B corridor, A types to B. Assert R forwards no NOISE_TRANSPORT from A while only TYPING is
  pending.

### Minor

**m10. Two gates have no negative test (mutants K6 and K7 survive)**
- Where:
  - `DefaultMessaging.kt:379`: the TYPING capability check;
  - `Inbox.kt:223`: the `hops == 0` receive check.
- What is wrong: removing either check leaves every test green. So "an older peer is never sent TYPING" and "a
  relayed TYPING is dropped" have no test.
- Tests:
  - a sim with B at `PeerCapabilities.NONE`: A's `setTyping(true)` sends no packet (count `session.send` calls,
    or B's malformed counter stays 0);
  - an Inbox test that feeds `InboundPayload(hops = 1, inner = Typing(true))` and asserts `typing` stays empty.

**m1. Delete for everyone can skip the DELETE for a message whose transmit is in progress**
- Where: `MessageDao.kt:397`. `left` keeps a target only when `outbox_state` is null or DONE, or `attempts > 0`.
- What is wrong: `attempts` grows only when the engine persists `markInFlight`, after `session.send` returned
  Sent. If a delete commits inside that window, the bytes are on the link but the row says PENDING, 0 attempts.
  The engine reads the row and encodes it before `session.send`, so the window starts there. No DELETE is
  queued, the reducer entry is Cancelled, and the peer keeps the message for good.
- Low probability: it needs a delete within milliseconds of sending to a nearby peer. Contrary to the dialog's
  promise.
- Fix: also queue a DELETE when the reducer has the entry transmitting. Or always send one for a target with an
  outbox row: it costs one packet and the receiver's tombstone makes it idempotent.
- Test: a DeliveryEngine test with a session fake that suspends inside `send`. Call `deleteMessages(forEveryone)`
  during the suspension, then assert one DELETE event is queued.

**m2. A capability-gated event is re-polled every 5 s while the older peer stays nearby**
- Where: `DeliveryEngine.kt:95-100`, together with the reducer's `NoSession` branch.
- What is wrong:
  - The gate answers `Transmitted(NoSession)` without counting an attempt, so `retryMs(0)` = 5 s, forever.
    Outbox expiry is not enforced before M4.
  - Every cycle persists Sending and then Queued (`markPending` runs `UPDATE message ...` on a row that does not
    exist). SQLDelight notifies the `message` listeners anyway, so `messagesOfChat` and `chatSummaries`
    re-query, and an open chat re-runs `markRead`.
  - No airtime, as the ADR says, but steady DB and UI churn during mixed-version use.
- Fix: park gated entries until `SessionEstablished` for that peer (no Retry timer), and do not Persist for
  event entries.
- Test: reducer test where a gated event against a NONE peer emits no `StartTimer(Retry)`, then leaves on
  `SessionEstablished`.

**m3. A read mark owed before Read receipts is turned off is still sent**
- Where: `Inbox.owedRead` (`Inbox.kt:191`); the setting is checked only in `DefaultChatRepository.markRead:82`.
- What is wrong: turning the setting off stops new marks. A mark already owed (the peer away) still goes on the
  peer's next session, piggybacked or standalone. The read happened while the setting was on, so this is
  defensible, but the Privacy page says "sends no marks".
- Fix: clear `read_owed` when the setting goes off, or check the setting in `owedRead`.
- Test: read a chat while the peer is away, turn the setting off, bring the peer back, and assert no 0x03 and no
  TLV 0x06 is sent.

**m4. Tombstone life assumes the 72 h Outbox expiry, which is not enforced before M4**
- Where: `DefaultMessaging.DELETED_KEPT_MS`. The comment at `OUTBOX_PERIOD_MS` says "Not enforced before M4".
- What is wrong:
  - A peer whose DELIVERY_ACKs keep getting lost can resend a message deleted on this phone after 96 h, and it
    reappears.
  - DELETE and REACTIONS events to an M2 peer never expire either.
  - The ADR's "only a copy held elsewhere longer than 96 h" is true only once M4 enforces expiry.
- Fix: state the dependency in the ADR, or purge tombstones only when no open pending_ack or outbox row names
  the message.

**m5. Unbounded tombstone growth from an authenticated peer**
- Where: `applyPeerDelete` (`MessageDao.kt:423`) inserts a tombstone for every target, whatever it is (unknown
  ids, your own messages).
- What is wrong: 32 rows per 256 B packet, purged only at start after 96 h. The pending_ack table already has the
  same shape, so this is a known class.
- Fix: tombstone an unknown target only up to a per-peer cap, or skip targets that are your own messages.

**m6. Typing start and stop can reach messaging out of order**
- Where: `ChatStoreFactory.kt:109` launches a separate coroutine per keystroke.
- What is wrong: `DefaultMessaging.setTyping` suspends on `settings.first()` and on `chats.peerOf` (io). A stop
  can therefore overtake its start. The stop is skipped (no start yet), then the start goes, and the peer shows
  "typing…" for 15 s after the composer was cleared.
- Fix: send typing changes through one conflated channel or a `Mutex` held around the whole call in the store or
  repository.

**m7. The fuzz test covers only codes 0x01-0x02**
- Where: `InnerPayloadTest.kt:147` (`1 + random.nextInt(2)`).
- What is wrong: the four new decoders are not fuzzed. The reviewer's 200 000-case run over all six codes found
  no exception.
- Fix: draw the first byte from all six codes, and use lengths up to 300 so the emoji list and 32 delete targets
  are reached.

**m8. Domain duplicates a wire limit**
- Where: `Chat.kt:70` (`MessageReactions.MAX_PER_PERSON = 8`) and `InnerPayload.MAX_REACTIONS = 8`.
- What is wrong: two sources for one rule.
- Fix: make the domain constant the rule and have messaging use it, as `MessageText.MAX_BYTES` already works.

**m9. The capability format needs an explicit amendment of the "PEER_STATE only" rule**
- Where: §5.5 says capabilities travel "only in PEER_STATE inside Noise (fixed decision)". ADR-004 and ADR-029
  say the handshake's 0x04 slot is "capabilities (PEER_STATE; empty in M2)".
- What is wrong: the draft defines 0x04's value as its own nested TLV (`0x01 chatFeatures`). The rule's intent
  holds: nothing public, everything inside Noise. But the fixed text must be amended by the ADR.
- The Wi-Fi Aware draft (034) will need capability flags too (ADR-015: `wifiAware`, `hotspotClient`, ...). The
  nested field numbers must be allocated in one place: §5.5 should get a sub-table for handshake 0x04.
- `chatFeatures` is fixed at 1 byte, so feature 9 needs a new field. The ADR should say so.

## Protocol and crypto, checked and fine

- **Capabilities are Noise-authenticated.**
  - Handshake message 2's payload is encrypted after `ee, s, es`, and message 3's after `s, se`. Changing or
    removing the 0x04 TLV breaks the AEAD tag, and the handshake fails.
  - The bind signature (`bitmessage/bind/1` over h before the payload, ADR-029) binds the signing key to the
    static key. The static key authenticates the payload.
  - So a stripping or downgrade attack needs the peer's static key. No new identity-key signature is added, so
    ADR-032's per-signature label rule is not touched. The draft's statement is correct.
- **Malformed or absent capabilities read as NONE.**
  - A peer is never cut off, and the session still forms (`PeerCapabilities.decode`, tested).
  - An unknown optional nested field is skipped. An unknown critical one makes all capabilities NONE, which is
    safe. Unknown bits are ignored.
  - Base already accepts 0x04 up to 64 B, so M2 peers take this build's handshake.
- **The map stays current.** `capabilities` is updated before `peers` and `established` emit. A new session
  overwrites the entry, so a peer that goes back to an M2 build reads NONE again.
- **Delete authorization.** The receiver removes a target only when `row.sender == requester` (mutant K1).
  - The chat check `row.peer_id == requester` is redundant today (K2 survives). It becomes meaningful with Live
    rows, whose `sender` is a fingerprint. Keep it.
  - Delete for everyone rejects any non-own row and any request spanning more than one chat (K3).
- **Delete edge cases.**
  - Replay: the Noise replay window, an idempotent tombstone and an `INSERT OR IGNORE` ack.
  - A delete before its message: the tombstone is checked in `insertIncoming`, which acks the message but does
    not show it.
  - A reaction after a delete: Ignored, through the tombstone.
  - No resend after a delete: the open Outbox entries close in the same transaction, and a sim test covers it.
- **Reactions.**
  - Accepted only for a message in that peer's private chat (K11).
  - Versions are last-writer-wins per reactor. A huge version only freezes the sender's own set.
  - Early sets: at most 64, held 5 min each, keyed (target, reactor), applied without a second ack.
- **Read.**
  - A mark is accepted only for an own message in that peer's chat (`ownMessageForRead`).
  - It acks through the reducer, which checks `entry.to == from`.
  - It never moves a status back.
- **Replies.** The quote join is limited to the same chat, so a peer cannot surface text from another chat by
  naming its id. replyTo must be exactly 16 B.
- **Decoders.**
  - Every new TLV has a length limit: the emoji list ≤ 265 B, delete ids ≤ 512 B.
  - An exact size is required where one applies. UTF-8 must round-trip, and emoji or targets must be distinct.
  - The emoji list rejects trailing bytes and has no critical extras. `decodeTotal` turns every `malformed` into
    Malformed.
- **Domain (`Chat.kt`, `ChatRepository.kt`, `Settings.kt`).** Plain Kotlin, no data or database types, keys as
  `MessageKey`.
  - Fits AGENTS.md: features call only the domain interfaces (no feature imports messaging or database).
  - The component tree follows the rules: the Delete dialog is a `ChildSlot` owned by `ChatComponent`; the emoji
    picker and who-reacted are sheets with their own stores; Privacy is a Settings panel subpage.

## Clash check with M3 work in progress

| Area | This PR | Live app branch (agent-ad6ff3b…) | Radio 1.2 branch (agent-af965a3…) |
|---|---|---|---|
| Numbers | inner 0x03, 0x04, 0x09, 0x0A; handshake 0x04 nested 0x01 | none | packet types 0x01-0x03, control frame 0x06: different spaces, no collision |
| `Message.sq` | `reply_to`, `read_at` (migrations) | `reply_to`, `sender_name` (in place) | — |
| `Chat.sq` | read columns, read queries | `insertLiveChat`, `chatSummaries WHERE kind = 'PRIVATE'` | — |
| `ChatsStateMapper.kt`, `ChatsStoreTest.kt` | `Read` status branch | Live row | — |
| MessageMenuComponent | `feature/chat/menu/message` | `feature/live/menu/message` (a different file) | — |
| SimNode, DefaultMessaging, core:mesh, core:transport | changed / — | — | mesh and transport only |

- Overlapping files (`comm` of the file lists): with the Live branch, `Chat.sq`, `Message.sq`,
  `ChatsStateMapper.kt` and `ChatsStoreTest.kt`. With the radio branch, none. With local main (794b73b, f38d6ff),
  none.
- Merge order:
  - The radio branch is independent of this PR.
  - Between this PR and the Live branch, the cost is B1 rather than text. Settle the schema policy first.
  - Then merge this PR first: its `reply_to` is the one Live needs, and Live's changes become `5.sqm` or stay
    in place under option (a).
  - The `ChatsStateMapper` conflict is a one-line `when` branch.
- Cross-layer with Live rows (chat kind LIVE, `peer_id` NULL):
  - `peerOfMessage` returns no peer, so you cannot react to a Live message.
  - `countInPrivateChat` and the `applyPeerDelete` chat check exclude Live rows.
  - `nextOwnSeq` uses `sender IS NULL`. Confirm that Live's own rows store a fingerprint in `sender`, as its
    `Message.sq` comment says, or own sequences would mix.

## Ownership (informational; one branch by Ruslan's agent)

| Area (CLAUDE.md) | Files |
|---|---|
| Lead | `core/domain` chat/Chat.kt, ChatRepository.kt, settings/Settings.kt; the ADR draft (correctly in `docs/drafts/`) |
| protocol-engineer | `core/protocol` (HandshakePayload, IdentityBinding, PeerCapabilities, SessionLayer, SessionManager, tests); `core/messaging` (InnerPayload, ReactionEmoji, Inbox, DeliveryEngine, DeliveryReducer, DefaultMessaging, Messaging, sim tests) |
| app-engineer | `core/database` (.sq, .sqm, MessageDao and its test), `core/data`, `core/resources`, `feature/chat`, `feature/tab/settings`, `feature/tab/main`, `feature/tab/chats`, test updates in `feature/profile` and `feature/root`, `shared/ui` |
| validation-engineer | `core/debugtools` tests (two fake updates) |
| radio-engineer | none |

`python3 .claude/hooks/ownership.py diff <agent> b0d0b48` lists those files outside each agent's area. The
whole branch spans four areas. The workflow would have had the lead write the domain interfaces first, then
split the work into protocol and app tasks.

## Claims in the ADR draft checked against the code

All of these hold:
- the event entries reuse the Outbox and DELIVERY_ACK;
- a superseded reaction set is marked DONE in the same transaction;
- duplicates are acked again;
- tombstones are purged at start after 96 h;
- TYPING with `hops > 0` is dropped on receive;
- the 10 s refresh and the 15 s stop cutoff;
- the read mark rides on the first ack chunk;
- the 400 ms standalone READ;
- `read_owed` clears only for the mark that was sent;
- Read never goes back;
- both settings work both ways in the repository;
- the schema numbering (`.sqm` n = schema n → n+1).

Not accurate:
- "M3 relays never carry it" (M2).
- "a word does not [pass]" in `ReactionEmoji` (M1).
- "without touching the air" is true, but see m2 for the 5 s churn.

## Device runs still owed (validation-engineer, after merge)

Listed in the ADR's Consequences, plus:
- an M2-main phone against this build, watching DB and UI churn for m2;
- the upgrade path chosen in B1, on both phones with real data;
- a reaction chip with RTL text, after M1.

## Re-review 1 (2026-12-11, head f632d99)

- Code: `feat/chat-protocol-extensions` at **f632d99**, base origin/main **4f1797a**. 4f1797a has:
  - `verifyMigrations` on in the convention plugin;
  - the baseline `databases/1.db`;
  - the CI step;
  - the ADR-027 amendment ("PR #5 first, then Live as 5.sqm").
- 56f49ae is 8c9f684 rebased. `git diff 56f49ae f632d99` holds only the fixes: 26 files, one commit per finding.
- Everything ran in a scratch worktree (removed afterwards). Nothing was posted on GitHub.

### Verdict: **merge**

Every finding of the first review is fixed, and each fix has a test that a mutant shows is needed. Two minor
points are left for a follow-up (R1, R2). Neither blocks the merge. Before or with the merge, the lead:
- accepts `ReactionEmoji` and the rule constant in `core:domain` (lead area; see below);
- moves the draft to `adr/035-…`;
- applies its "Changes to 05-wire-format §5.5": the four rows, the free range now 0x0B-0x0F, and the handshake
  0x04 sub-table.

### Runs

| Check | Result |
|---|---|
| `:core:database:verifySqlDelightMigration` (forced with `--rerun-tasks`) | `verifyCommonMainAppDatabaseMigration` ran, BUILD SUCCESSFUL |
| Host tests: domain 6, messaging 101 (1 skipped, the existing `@Ignore`), protocol 44, data 4, database 20, feature:chat 73, feature:tab:settings 12 | 0 failures |
| `databases/1.db` against main f38d6ff's `.sq` CREATE statements | identical (tables, columns, indexes) |
| Real SQLite 3.53 upgrade: copy of 1.db, seed rows (peer, chat, a SENT message, an IN_FLIGHT outbox row), then `1.sqm`..`4.sqm` with `foreign_keys=ON` | rows kept: outbox 7 / IN_FLIGHT / 2 attempts / packet 42, `payload` NULL, `reply_to` NULL, `read_owed` 0. `integrity_check` ok, `foreign_key_check` empty. The schema is identical to a fresh install from the head `.sq` files (15 objects), and `outbox_state` and `outbox_recipient` exist once each |

**`2.sqm` `DROP INDEX IF EXISTS`:** correct on real SQLite.
- On a phone, the two statements drop the old `outbox` indexes one statement earlier than `DROP TABLE` would.
- `IF EXISTS` keeps it safe if either index is missing.
- Both indexes are then created on the rebuilt table under the same names, which the upgrade above confirms.
- Nothing in it needs more than SQLite 3.22 (Android 10).

### Findings of the first review

| # | Fix | Evidence |
|---|---|---|
| B1 | Policy settled on main (ADR-027 amended, verify in CI, 1.db). This PR's `.sqm` files verify against 1.db. The ADR fixes the meaning of `reply_to`, and Live comes as `5.sqm` after this PR | runs above |
| M1 | Allow-list in `core:domain` `ReactionEmoji` (Extended_Pictographic + regional indicators; only ZWJ, FE0F, skin tones, tags; strict keycaps). Used by the sender and the decoder | probe below; mutants K16, K19 |
| M2 | `setTyping` needs `peer in mesh.neighbors` (its own Ready link) besides `nearby`. The ADR now says "never sent over a relay" and keeps the receiver's `hops == 0` drop | mutants K6, K7, K15 |
| m1 | Every deleted own message gets a DELETE, queued ones too | `deleteForEveryoneRemovesOwnMessagesAndQueuesOneEventForAllOfThem` |
| m2 | `DeliveryEvent.Parked`: no Retry timer and no Persist; released only by `SessionEstablished` | mutant K20 (3 tests) |
| m3 | Turning read receipts off runs `dropOwedReadMarks` | `readReceiptsOffDropsTheOwedReadMarks`, `turningReadReceiptsOffDropsEveryOwedMark` |
| m4 | The ADR states that the 96 h tombstone life depends on M4's expiry | ADR rule 5, Open question 6 |
| m5 | No tombstone for your own or other peers' messages; one for unknown ids only below 1 024 per sender | mutant K21 |
| m6 | A conflated channel, one consumer, so typing calls are serial | `typingChangesGoOneAtATimeAndTheNewestWins` |
| m7 | The fuzz covers all six codes plus damaged valid payloads | `damagedPayloadsOfEveryCodeNeverThrow` |
| m8 | `InnerPayload.MAX_REACTIONS = MessageReactions.MAX_PER_PERSON` | diff |
| m9 | The ADR amends the PEER_STATE-only rule and adds the handshake 0x04 sub-table. A ninth chat feature needs a new field | ADR rule 2 |
| m10 | Tests added for the TYPING capability gate and the `hops == 0` drop | mutants K6, K7 |

### Mutants (head f632d99)

| # | Mutant | Result | Killed by |
|---|---|---|---|
| K6 | drop the TYPING capability check in `setTyping` | killed (survived before) | ChatExtensionsSimTest.typingIsNotSentToAPhoneThatDoesNotAnnounceIt |
| K7 | accept TYPING with `hops > 0` | killed (survived before) | InboxTest.typingThatCameOverARelayIsDropped |
| K15 | drop the new direct-link check (`mesh.neighbors`) | killed | ChatExtensionsSimTest.typingIsNotSentWithoutADirectLink |
| K16 | allow-list: any other code point accepted (`else -> Unit`) | killed | ReactionEmojiTest.wordsPunctuationAndInvisibleCharactersAreNot |
| K17 | allow-list: drop "a sequence starts with an emoji" | **survived** | R1 |
| K18 | allow-list: `return true` instead of `hasEmoji` | survived, **equivalent**: with K17's check in place, `hasEmoji` is always true | — |
| K19 | decoder skips the emoji check | killed | InnerPayloadTest.reactionsThatAreNotEmojiOrTooManyAreRejected, damagedPayloadsOfEveryCodeNeverThrow |
| K20 | parked events never released | killed | DeliveryReducerTest (2), ChatExtensionsSimTest.aPhoneWithoutReactionsIsNotSentThemUntilItUpdates |
| K21 | no tombstone cap | killed | MessageDaoTest.aPeersDeleteRemembersNoOwnMessageAndAtMostTheCapOfUnknownIds |

### Emoji probe (`ReactionEmoji.isValid` at f632d99)

- Rejected (the first review's whole set): `да`, `привет`, `中文`, `!!!`, `<>`, U+202E, U+200B, a bare U+FE0F.
  Also rejected: `❤` + U+FE0E (text style), `👍` + U+202E.
- Accepted:
  - ZWJ sequences: family, `👩‍❤️‍💋‍👨`, `🏳️‍🌈`, `🫱🏻‍🫲🏿`;
  - skin tone `👍🏽`;
  - flags `🇬🇪` and Scotland (a tag sequence);
  - `©` and `↔` (both Extended_Pictographic, so this is right).

### What is left (minor, follow-up; does not block)

**R1. The allow-list checks code points, not the shape of one emoji.**
- Where: `core/domain/.../chat/ReactionEmoji.kt:18-31`.
- Accepted today:
  - several emoji as one reaction: `👍` × 8 (32 B) or `🇦🇧🇨🇩`. Eight such "emoji" per person show 64 glyphs,
    which works around the limit of 8;
  - `👍🏽🏽🏽` and a trailing ZWJ (`👍` + U+200D);
  - a lone regional indicator `🇦`;
  - `👍` followed by tag characters spelling `hidden!`: up to 7 invisible ASCII characters carried in a reaction.
    It is not drawn, but the text can be copied.
- Mutant K17 also survives: no test has a modifier or joiner before the emoji (`🏽👍`, U+200D `👍`).
- Fix:
  - a modifier must follow a pictographic;
  - ZWJ must sit between two pictographics;
  - regional indicators only as exactly one pair;
  - tags only after U+1F3F4 and ending in U+E007F;
  - no two pictographics without ZWJ between them.
  - Tests: those strings, plus `🏽👍`.
- The KDoc's "one emoji" holds once this is in.

**R2. The Unicode table is pinned to 15.1.** Emoji from later Unicode versions in Extended_Pictographic's
reserved blocks already pass. A new emoji outside them would be Malformed on the wire and its reaction dropped
without notice. Note in the ADR that a Unicode update changes the decoder.

### Domain code (lead area)

- `core:domain` `chat/ReactionEmoji.kt` and `MessageReactions.MAX_PER_PERSON`: pure Kotlin. No I/O, no data,
  database or messaging types, no dependencies.
- Messaging imports the domain rule. That is the direction AGENTS.md allows (messaging depends on domain, not
  the reverse).
- The data layer's new `MessageDao` use in `DefaultSettingsRepository` stays in `core:data`.
- The lead should accept the file as its own: an engineer wrote it in the lead's area.

### Device runs owed (validation-engineer)

- The first review's list.
- The upgrade from a main-f38d6ff install with real messages to this build on both phones: the `.sqm` path with
  data, not a fresh install.
