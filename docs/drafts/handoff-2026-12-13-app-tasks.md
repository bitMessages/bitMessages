# Tasks for the second agent (from the lead, 2026-12-13)

App-layer tasks that can be built while the radio and protocol work goes on in the lead's session. Each task is
one branch from the latest `main` and one pull request. **Updated 2026-12-16** after the design-against-code audit.

Two streams can run at the same time. Inside a stream, start the next task after the earlier one is merged:
- **Stream A, the Chats list:** 1, then 2, then 6.
- **Stream B, Settings, About and the chat screen:** 3, then 4, then 7. Task 7 waits for the emoji pull request, which changes the same chat screen.

| # | Task | Size | Schema change |
|---|---|---|---|
| 1 | Search and tab bar: the open points from PR #7 | small | no |
| 2 | Chats: pin, archive, mute | large | **yes, schema 7** |
| 3 | Open-source licences screen, and the source code link | medium | no |
| 4 | Settings: Live area history | small | no |
| 5 | Forward a text message: **done**, PR 18 | medium | no |
| 6 | Unread counts on Chats | medium | only if needed; after task 2 |
| 7 | Chat screen: typing bubble, "Copied" on iPhone, message info | medium | no |

## Rules for every task

- Read `AGENTS.md` first, then the contract (`XxxComponent`) and its `PreviewXxxComponent`. The designs are already
  built as previews in `shared/ui`; a task adds the `Default` component, store, mapper, data and wiring. Do not redesign.
- **Do not edit** `core/messaging`, `core/transport`, `core/mesh`, `core/protocol`, `core/crypto`, `core/vault` or
  `core/testing`. Two open branches change them. If a task seems to need it, stop and write the request in the PR.
- `core/domain`, `gradle/`, `build-logic`, `settings.gradle.kts`, `AGENTS.md` and `docs/architecture` belong to the lead.
  The additions to `core/domain` named in a task below are approved. Anything else there goes in the PR as a request.
- A new ADR is a draft in the PR description with a number from 050 up; the lead keeps the numbers below 050.
- Only task 2 may add a migration without asking. Never edit `1.sqm` to `5.sqm`.
- No phones and no installs. Features are tested together on the devices later. Say "implemented, not
  device-verified" in the PR.
- Every user-visible text in English and Russian. Never log message text, names or keys.
- One logical change per commit. Tests come with the change.
- Before the PR: host tests of every module you changed, `:sharedLogic:testAndroidHostTest`,
  `:androidApp:assembleDebug`, `:sharedUI:compileKotlinIosSimulatorArm64`, `checkNoKotlinRandom`; with a schema change
  also `verifySqlDelightMigration`. Put the results in the PR, including failures and what was not run.
- Sheets, dialogs and menus are children in a `ChildSlot` of the component that shows them. A store never holds "sheet open"
  state, and one-off events are Labels or Outputs (AGENTS.md, "Components and DI"). PR 19 was closed over this.
- Component-tree changes are reviewed by the lead's reviewer before the merge. Leave the PR open for that.

## 1. Search and tab bar: the open points from PR #7

Source: `docs/reviews/2026-12-12-pr7-floating-tab-bar.md`, minors 5, 6, 7, 8, 10, 11 and 13, with the test each one names.

- For 9, only correct the artifact name in the header of `AppNavigationSuiteScaffold.kt`, and add the copied source to
  `docs/licenses/dependency-audit.md` (§1 and §3c).
- In 13, `AGENTS.md` is already updated. Remove the unused `onSearchChanged` and `Search` intents of Chats and People
  only if nothing calls them, tests included.
- Also here: the search on Chats does not find Saved messages (`SearchStoreFactory` reads only `chats()`; review of PR 18,
  finding 6).
- Skip 12 (a slow tap selects nothing): it is a design question for Ruslan.
- The TalkBack part of 11 needs a device: list it in the PR.

## 2. Chats: pin, archive, mute

Contracts: `ChatsComponent` (`ChatAction`, `Section`, `archived`, `selection`), `page/archive/ArchiveComponent`.
Design: 13-ui-coverage C2; columns in 06-storage §6.1 and its index table.

- **Schema 7 (`6.sqm`):** `chat.pinned`, `chat.archived`, `chat.muted`, each `INTEGER NOT NULL DEFAULT 0`. A migration
  test keeps existing chats, messages, `user_wrote` and the Live row.
- **Approved in `core:domain`:** `pinned`, `archived`, `muted` on `ChatSummary` (default false), and on
  `ChatRepository`: `suspend fun setPinned(chats: Set<ChatId>, on: Boolean)`, `setArchived(…)`, `setMuted(…)`.
- **Rules:** pinned chats are in the Pinned section, newest activity first. Archiving a chat unpins it. An archived chat comes back when
  a **new message from the peer** is stored, unless it is muted; do it in the same transaction as the insert. A
  duplicate, reaction, receipt or typing signal does not bring it back. Sending to an archived chat also brings it back.
- **Screens:** swipe right pins, swipe left archives; long press selects; the selection bar and the screen-reader
  actions offer the same. `ArchiveComponent` gets its Default and opens from the Archived row. Search finds archived
  chats too.
- Muted has no effect on notifications yet, because there are none (M8). It shows the icon and keeps a chat archived.
- **Not in this task:** Delete chat and its Undo. They touch the Outbox and the known-peer rule; leave `Delete` out of
  `actions`.
- Tests: the migration, every rule above in the DAO tests, the store, the mapper (sections and their order), the panel.

## 3. Open-source licences screen

Due before the first store upload (12-milestones, "Pre-release items" 2). Contract: `AboutComponent` (`hasLicenses`,
`onLicensesClicked`). Source of truth: `docs/licenses/dependency-audit.md`.

- A Licences page opened from About: a list of components, each with its name, version, licence and full notice text.
- It must cover: the Apache-2.0 libraries and their NOTICE files, MIT, Bouncy Castle and BSD notices, the Unicode
  licence (audit row 9a), Material Symbols, the copied Material scaffold, and on iOS the libraries inside skiko (Skia,
  HarfBuzz, ICU and the others in audit row 4).
- Bundle the texts as resources; the app has no internet access. Take each text from the component's own source or
  published artifact. If one cannot be found, list it in the PR; do not write one from memory.
- Prefer a checked-in file made by a script in `scripts/` over a new Gradle plugin. A new dependency or plugin needs
  the lead's OK first.
- A test fails when a shipped library in `gradle/libs.versions.toml` has no entry in the list.
- Licence texts stay in English; the screen's own labels are in both languages.

- **Source code link:** set `sourceCodeUrl` to `https://github.com/yet1other/bitMessage`. The repository is public under GPL-3.0.
  It is a commit of its own and can go first. The app only opens the link in the browser; it needs no network permission.

## 4. Settings: Live area history

Contract: `page/chats/ChatsAndMediaComponent`, only its Live area history row. Storage and behaviour exist:
`core/data/.../live/LiveRetention.kt` (row key `live_history`; `ClearOnLeave` is the default, or `OneDay`).

- **Approved in `core:domain`:** move `LiveHistory` (`ClearOnLeave`, `OneDay`) from `core:data` to the settings package,
  and add `val liveHistory: Flow<LiveHistory>` and `suspend fun setLiveHistory(history: LiveHistory)` to
  `SettingsRepository`. The stored values and the key stay the same: test that an old value is still read.
- The Settings list gets the Chats and media row. The page shows **only** the Live area row; Group history, Outbox
  period and Auto-download stay hidden until their features exist. Make those Model fields nullable.
- Switching to `ClearOnLeave` does not delete anything at once. The existing rule does it on the next entry.

## 5. Forward a text message

Contract: `feature/chat/.../sheet/forward/ForwardComponent`, with `ForwardSheet` in `shared/ui`. It was held back until M4;
the lead releases it now for **text to private chats only**.

- Targets from `ChatRepository.chats()`, sent with `sendText`. Reach is `Nearby` or `WaitsInOutbox`. No groups, photos or files.
- Offer Forward in the message menu and in the selection bar, for both your own and the peer's texts.
- Several messages go in list order to each chat. A forwarded message is a new message of yours: it carries no
  reply, reactions, original time or author. The recipient cannot see that it was forwarded; say so in the KDoc.
- Send works once: a double tap must not send twice. If the sheet closes while sending, the rest is still sent, so
  do not run it in the sheet's own scope; choose the owner and explain it in the PR.
- A message deleted while the sheet is open is skipped. `NoSuchChat` and `Invalid` must not stop the other targets.
- Update the old "keeps it Preview only" KDoc. Tests: store, menu, selection, order, double tap.

## 6. Unread counts on Chats

Contract: `ChatsComponent.Row.unread`; the column `chat.unread` exists and nothing uses it.

- **Approved in `core:domain`:** `unread: Int = 0` on `ChatSummary`.
- A new stored message from the peer adds one, in the insert's transaction; a duplicate adds nothing. Opening the chat
  with its newest messages on screen (`markRead`) sets it to 0, **also when read receipts are off**. Deleting an unread message lowers the count.
- `markRead` is called by the chat screen and passes through code that also sends read receipts. First check where the
  count can be reset without editing `core/messaging`. If it can't, stop and write the request in the PR.
- The badge is neutral for a muted chat (task 2).
- After an update from an older schema the old messages must not all show as unread.

## 7. Chat screen: typing bubble, "Copied" on iPhone, message info

Start after the emoji pull request is merged. Three commits, one per part.

- **Typing bubble:** three dots at the bottom of the list while `model.typing`, besides the text in the header. It is not a
  message: no selection, no menu, not in the counts, and it must not scroll the list when the user reads older messages. It stays still with reduced motion, and a screen reader
  hears the header only.
- **"Copied":** a short snackbar after Copy on iOS. Android shows its own since Android 13, so there only below 13.
- **Message info:** fill what the database already has. `message` keeps `sent_at`, `received_at`, `delivered_at`, `read_at` and
  `hops`.
  - **Approved in `core:domain`:** `MessageDetails(sentAt, receivedAt, deliveredAt, readAt, hops)`, all but `sentAt` nullable, and
    `suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails?` on `ChatRepository`. One new read query is fine.
  - Fill `steps` and `path` from it. The hop count is a claim of the relays, not verified: show it, never decide by it. Null means no
    row. First check in which direction `hops` is stored; where it is not, show no Path row.
  - **Leave out "Waited in Outbox N min":** the time of the first transmission is not stored. It comes with M4.

## Backlog (no owner yet)

- **Wipe screen text (review of PR 18, finding 5), small:** with "Also erase Saved messages" off it still asks "Erase
  everything?". It should say that Saved messages stay (ADR-052). After the wipe fix is merged.

## What the audit found that is not a task here (2026-12-16)

| Item | Where it goes |
|---|---|
| Settings > Network, turning the mesh off, battery modes | the team: phase 3, steps 3.10 and 3.11 (`m3-phase3-plan.md`), before the beta |
| Help relay messages, pause, notification action, Quick Settings tile | the team: step 3.11, before the beta |
| People tab | the team: step 3.8, after the peer directory (3.4) |
| Outbox: Cancel, Retry, Send again; "waited in Outbox" in message info | the team: M4; it needs `core:messaging` |
| Delete chat with Undo, Clear history | M4: they touch the Outbox and the known-peer rule |
| "+" menu on Chats | New chat with People (3.8); New group M6 |
| Nickname menu in the Live area | not small: nothing leads from a Live author to a private chat yet. Message privately with 3.8 at the earliest, Block M5 |
| "Update required" screen has no buttons | intended (`parallel-work.md`, package A): no store link exists. Look again at the first store upload |
| Push-to-talk, the title-pill transition, focus order | wait for a decision or a design from Ruslan |

## Not for this round

The lead's session does these, because they depend on the open branches or on decisions not yet made:

- everything in radio, relay, announces, retries and delivery; phase 3 (relay) with the network chip and People;
- Outbox screen, message expiry, Failed and Send again (M4);
- nicknames in private chats, QR, verification, favourite and block (M5); groups (M6); files and photos (M7);
  background and notifications (M8); emergency wipe (M9).
