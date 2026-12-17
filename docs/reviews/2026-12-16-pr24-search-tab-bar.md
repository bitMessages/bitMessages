# Review: PR #24, search and tab bar minors, Saved messages in search

Date: 2026-12-16. Head `3179b88f`, diff `origin/main...refs/review/pr24` (22 files, +442 -74).

## Verdict

**Merge.** No blocker and no major. Minors 5-11 and 13 of the PR #7 review are fixed in code, and Saved messages is found and
opened correctly. The four minors below can follow later; 1 is a one-test addition. Minors 5, 6, 10 and 11 still need the
device look that the PR lists.

## Findings

### 1. Minor: no test covers the line that turns Saved messages on in Chats' search
`feature/tab/main/.../search/DefaultSearchComponent.kt:28`

The store tests pass `withSavedMessages = true` themselves, and the fake in `SearchComponentTest` has an empty `summary`.
Failure case: I set this line to `withSavedMessages = false`. The feature was off in the app and all 61 tests still passed.
Test to add: in `SearchComponentTest`, a fake with a note; Chats' search finds it and a tap sends `OpenChat` with the Saved
chat's id; People's search does not find it.

### 2. Minor: searching for "Saved messages" by name says "no results"
`feature/tab/main/.../search/mapper/SearchStateMapper.kt:47-49`

Failure case: type "Saved" or "Избранное" on Chats when the newest note lacks that word. The result is "no results", and the hint under it
says that search looks in chat names (`strings_search.xml:16`). The row itself shows that name.
The PR states this limit, and the Chats list's filter has the same one. The UI can pass the localized name to the mapper, or the lead can accept it.
Test: a query that matches the localized name returns the Saved hit.

### 3. Minor: three fixes have no test that fails without them
- Minor 5: `HazeBand.kt:63`, `Frosted.kt:20`. The PR says so; Haze's resolved style is internal.
- Minor 6, the bar: `AppNavigationSuiteScaffold.kt:158`. The test checks `navigationShowSpec()`, not that the scaffold uses it.
- Minor 7, the cancelled gesture: `TabSearch.kt:94-102`, the spring back.

I reverted all three together and the 26 `:sharedUI` tests passed. `SearchFoldTest` checks the formula only; the test that
guards minor 7 is the one in `SearchComponentTest`. Minors 10 and 11 have no test either, as the PR says. These need Compose UI tests,
whose dependency is the lead's decision.

### 4. Minor, not new: folding the window still leaves search open under a chat
`feature/tab/main/.../panel/chats/DefaultChatsPanelComponent.kt:103,117-120`

`openChat` closes search only if the mode is already one pane; `setMode` does not close it. Failure case (code reading): on an unfolded
foldable, open search, open a result beside it, then fold. The chat covers the screen while the hidden floating bar
composes the search field, which asks for focus and the keyboard (`BarSearch.kt`, `CompactSearchField`). Back then lands in the
search, not on the list. Also, the KDoc says every way in uses `openChat`, but "View profile" in the Live area
opens the chat directly (line 89).
Test: two panes, search open, `openChat`, then `setMode(SINGLE)`; assert that search is closed.

## Each minor of the PR #7 review

| Minor | Fixed | Test fails without the fix |
|---|---|---|
| 5 Reduce Transparency | Yes, read: both band styles turn blur off; Haze 2.2.0 has a separate fallback tint, set to 94 % | No test |
| 6 Reduce motion | Yes | Tab fill: yes, run. Bar: no (finding 3) |
| 7 Back gesture | Yes | Finished gesture: yes, run. Cancelled: no (finding 3) |
| 8 `openChat` closes search | Yes | Yes, run (2 tests fail). It calls the panel, not `TabComponent.openChat` as the review named |
| 9 Licence record | Yes: names and versions match the audit's §3d and `libs.versions.toml` | n/a |
| 10 People scroll place | Yes, read: the state is above the cross-fade, as on Chats | No test |
| 11 Text and touch sizes | Yes, read | No test; TalkBack needs a device |
| 13 Old KDoc | Yes; the intents stay because tests and previews call them, as the task allows | n/a |

## Answers to the questions

- **Saved messages.** Only the newest note is searched, as with the last message of a chat. The row has its own icon and name, first in the
  whole list and first among the last-message matches, but under the same "Chats" header. The hit has no unread count and `nearby` is false;
  nothing writes to unread or reach.
- **Rows read.** A search reads no rows: it filters the state in memory. The summary query returns one row (newest note through the index
  `message_chat_sort`) and runs again after changes to its tables, also while search is closed. The query runs on the IO dispatcher.
  The text match runs on the main thread, as it did for chats; this adds one string.
- **Logs and saved state.** No log call in the changed code, and the store factory is the plain one. Only `active` is saved, not the query or the note.
- **Architecture.** No new sheet, menu or "open" flag. No selection is passed into a list. One and two panes are both tested. Implementations stay `internal`.
  The only file outside the app-engineer's area is `docs/licenses/dependency-audit.md`, which the task asked for.
- **Accessibility.** The largest font scale is 1.8 on iOS (Compose 1.13.0) and 2.0 on Android, so a 24 sp line needs at most 48 dp and fits. The clear
  button is 48 x 48 dp. The Saved row reads its name, then the note; `saved_title` and `common_clear_search` exist in en and ru.
- **Conflicts.** None with `main`, #25 or #26, and no shared files. **#25 and #26 conflict with each other** in five files:
  `DefaultSettingsPanelComponent.kt`, `SettingsPanelComponent.kt`, `SettingsPanelComponentTest.kt`, `SettingsBindings.kt`, `SettingsPanelContent.kt`.

## What was run and what was only read

Run in a temporary worktree at `3179b88f`, now removed:
- `testAndroidHostTest`: `:feature:tab:main` 61, `:sharedUI` 26, `:sharedLogic` 23, no failures. These match the PR's numbers.
- `:sharedUI:compileKotlinIosSimulatorArm64` and `checkNoKotlinRandom`: passed. The PR had not run the iOS compile.
- Five runs with fixes reverted, as noted above.
- `ownership.py diff` and `git merge-tree`.

Not run: `:androidApp:assembleDebug` (the PR reports a pass; CI `android` is green, CI `ios` was pending), iOS tests, any screen, simulator or phone.
Everything marked "read" and finding 4 come from the code only.

**merge**
