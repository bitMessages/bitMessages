# Review: PR #6, one emoji per reaction (2026-12-13)

- Branch `origin/feat/reaction-emoji-sequences`, head `c0350fe`; base `f632d99` (merged in PR #5).
- Contracts: ADR-035 §1 and §4; findings R1 and R2 of [the PR #5 review](2026-12-11-pr5-chat-extensions.md).
- Already accepted and not questioned here: `ReactionEmoji` and the limit in `core:domain`, 35 B, the 15.1 RGI lists.

## Verdict: merge

- R1 is fixed. The validator and its tables are correct.
- Finding 1 is major but not a reason to hold this PR. It can't happen with today's picker: its longest emoji is
  14 B, it has no skin tones, and all 1 059 entries are RGI, so old and new builds both accept them.
- **Finding 1 must be fixed before any build can send another emoji**: skin tones, keyboard input, or newer Unicode
  tables.
- With the merge, make the document changes at the end. The ADR sentence in finding 2 is wrong as written.

## Runs

Trial merge with `origin/main` (2b0cb7c) in a scratch worktree, now removed. Merging into local `main` (3c13fd2) is
also clean (`git merge-tree`); git follows the rename and applies the draft's edits to `adr/035-chat-extensions.md`.

| Check | Result |
|---|---|
| Host tests `core:domain`, `core:messaging`, `feature:chat` | 189 run (12 + 104 + 73), 0 failed. This includes 4 temporary probes; `EmojiCatalogTest` passes |
| iOS compile and tests | not run |
| Generator | reproducible: output **byte-identical** to the committed file. Inputs rebuilt from Node 22's own RGI data (Unicode 16 less the new flag CQ), not downloaded from unicode.org; the two date headers were copied from the file |
| `PICTOGRAPHIC` table | equal to Node's Extended_Pictographic, 3 537 code points |
| Ownership | `core/domain/**` and `scripts/unicode/**` are outside the protocol area. Domain is accepted by the lead; the script needs the same yes |

## Answers

**1. Exactly one emoji.** Yes.
- All 3 790 RGI strings of Unicode 16 were tried. Six fail, as intended: the five lone skin tones and the new flag CQ.
- All 1 252 unqualified and minimally qualified forms (some or all U+FE0F missing) **pass**, so a keyboard that
  leaves out U+FE0F is safe.
- I inserted 14 odd code points (ZWJ, VS15, VS16, tone, bidi, zero-width, tag, cancel tag, letter, accent and others)
  at every position of every string. Only a redundant U+FE0F after an element still passes; it is invisible and
  carries no text.
- Rejected non-RGI forms that some platforms have produced: a tone next to U+FE0F (`1F575 FE0F 1F3FB`,
  `261D 1F3FB FE0F`), families with skin tones, the Texas flag, Windows ninja cats. This is acceptable, because the
  sender refuses them too.

**2. One rule on all sides.**
- Sender (`InnerPayload.Reactions.init`) and decoder (`InnerPayload.kt:224`) both call `ReactionEmoji.isValid`. The TLV
  limit comes from `ReactionEmoji.MAX_BYTES`. The database has no rule of its own; rows only come through those two.
- *A phone with the old 32 B rule:* yes, the whole REACTIONS payload is Malformed, never acked, and resent without end
  (finding 1). This concerns 95 emoji, all 35 B: the kisses with two skin tones. The picker offers none of them.
- *Reactions stored under the old rule:* still shown, because reading does not validate. An own one can be removed if
  what is left in the set is valid. If an own set held an invalid emoji, every other change to that set would return
  `Invalid` without a message. The picker could never create such a set.

**3. An emoji newer than 15.1.**
- A single new emoji in a reserved range passes (`1FAE9` of 16, `1FACD` and `1F6D8` of 17).
- New flags, ZWJ sequences and toned emoji fail: flag CQ (16), ballet dancers and toned wrestlers (17).
- The payload is then resent without end, which is **not acceptable**. See finding 1.

**4. Cost and license.**
- Startup: nothing. The tables are built on first use; the ZWJ map (254 entries) is lazy.
- Memory: about 4 KB of source strings, and by estimate under 100 KB on the heap once used. A check of a four-element
  ZWJ emoji takes about 3 µs on the JVM.
- License: not recorded. See finding 3.

## Findings

### Major

**1. One emoji the receiver does not know is resent every 30 s without end, and 16 of them stop all messages to that
peer.** Not caused by this PR, but its rule rejects more future emoji than the old one (new ZWJ sequences, flags, tones).
- Where: `core/messaging/.../inner/InnerPayload.kt:224` (Malformed) → `inbox/Inbox.kt:204` (dropped, no ack) →
  `delivery/DeliveryReducer.kt`, `AckTimeout` (Queued and sent again at once, no backoff) and `settle` (oldest first,
  `WINDOW` = 16).
- The capability bit does not help: both builds announce reactions. The 72 h expiry comes only with M4.
- Evidence, two simulated phones, A sends flag CQ in an otherwise valid REACTIONS:

  | Unknown reactions from A | After 1 h |
  |---|---|
  | 1 | 122 copies received, still open; the chip stays pending |
  | 15 | 1 830 copies; a text sent afterwards is delivered |
  | 16 (on 16 messages) | 1 952 copies; a text sent afterwards is **still SENDING and never reached B** |

- Fix (protocol):
  - The decoder separates structure from meaning. Broken structure stays Malformed. A well-formed list with an entry
    this build does not accept gives a `Reactions` with the known emoji only. It is stored and acked, and the skipped
    entries are counted.
  - The known emoji stay visible, words and hidden text are still never shown, and the sender stops.
  - Entries over 35 B need the same treatment, so the TLV limit needs some headroom.
- Separate follow-up for the delivery engine: backoff after repeated `AckTimeout`s, so an event that is never acked can't
  hold the window.
- Test: in `ChatExtensionsSimTest`, 16 REACTIONS with flag CQ beside 👍, then a text. The text is delivered,
  `openDeliveries` is 0, B shows 👍.
- Note: the fix helps only phones that have it. The sooner it ships, the fewer builds stay without it.

### Minor

**2. The ADR text says an older phone "drops the new emoji until it updates".** That is not what happens (finding 1):
the older phone drops the **whole set**, and the sender resends it. `docs/drafts/2026-12-11-adr-chat-extensions.md`,
"Unicode version". Replacement text below.

**3. The Unicode License is not recorded.** `ReactionEmojiData.kt` is derived from Unicode data files, but neither it nor
`scripts/unicode/reaction_emoji_data.py` names the license. Audit row 9 covers only `EmojiCatalog.kt` and says
"No data file is bundled". Add the license line to the generator's header, regenerate, and add the audit row below.

**4. Two limits have no test** (surviving mutants):
- `InnerPayload.kt:115`, the TLV limit put back to the old 8 × (1 + 32): no test sends a list over 265 B.
  Test: eight different two-tone kisses (8 × 35 B, 289 B list) round-trip.
- `ReactionEmoji.kt`, `isSubdivisionFlag` without `points.last() == CANCEL_TAG`: passes all tests.
  Test: `"🏴" + tags("gbsct") + "👍"` is invalid.

**5. Two spellings of one emoji count as two reactions.** `❤` and `❤️` (also `😀` and `😀` + U+FE0F) are both valid and
differ as strings, so one person can show the same emoji twice, and a tap on a peer's `❤` adds a second chip beside your
`❤️`. The picker always sends one spelling, so this can wait. Fix it with keyboard input: send the fully qualified
form, and compare without U+FE0F.
Test: a set of `❤` and `❤️` is a duplicate.

## Mutants (8, on the validator and codec limits)

| # | Change | Result |
|---|---|---|
| 1 | `MAX_BYTES` 34 | killed |
| 2 | TLV limit 8 × (1 + 32) | **survived**, finding 4 |
| 3 | a tone on any single emoji | killed |
| 4 | tones on any ZWJ element | killed |
| 5 | toned-only pairs may have equal tones | killed |
| 6 | tag flag without the cancel-tag check | **survived**, finding 4 |
| 7 | any two regional indicators | killed |
| 8 | decoder skips the emoji check | killed |

## Text to change with the merge

**`docs/architecture/05-wire-format.md:104`**, replace the row:

```
| 0x04 | REACTIONS | eventId(16), target(16), version(8), emoji list (0..8 emoji, 1..35 B UTF-8 each, each one emoji of ADR-035 rule 1) |
```

**`docs/architecture/adr/035-chat-extensions.md`**: the merge brings the new "Emoji list", "What counts as an emoji",
"Unicode version", table row and §4 limit by itself. If it is merged some other way, lines 56-65, 82 and 141 must
change to the draft's text. Then, in "Unicode version", replace the sentences from "A new flag, ZWJ sequence" to
"until it updates." with:

```
  A new flag, ZWJ sequence, toned emoji or tag flag is not known to these tables, and neither is an emoji over 32 B
  (a kiss with two skin tones) to a build from before PR #6. Such a phone treats the whole REACTIONS payload as
  Malformed: it keeps the old set and sends no DELIVERY_ACK, so the sender resends the event every 30 s until the
  Outbox expiry (M4), and 16 such events fill the delivery window to that peer. So no build may send an emoji outside
  Unicode 15.1, or offer skin tones, before the decoder acks a well-formed set and skips the emoji it does not know
  (review 2026-12-13, finding 1). Regenerating the tables for a newer Unicode changes the decoder: it is a
  wire-compatibility change, recorded in an ADR.
```

**ADR-035 status line**, append: `Reactions: one emoji per reaction and 35 B with PR #6 (2026-12-13).`

**`docs/licenses/dependency-audit.md`**, a new row after 9 (and delete "No data file is bundled." in row 9):

```
| 9a | Reaction emoji tables (`core/domain/.../chat/ReactionEmojiData.kt`, generated by `scripts/unicode/reaction_emoji_data.py`; the `PICTOGRAPHIC` ranges in `ReactionEmoji.kt`) | Unicode 15.1 | Derived from Unicode data files (`emoji-sequences.txt`, `emoji-zwj-sequences.txt`, Extended_Pictographic). Unicode License v3 (permissive) | Yes | Compatible | Keep the Unicode copyright and permission notice in the app's open-source notices. |
```
