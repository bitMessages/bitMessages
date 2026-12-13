# Review: PR #7, floating tab bar and search in the tabs

Date: 2026-12-12. Scope: `git diff 3089a97^1...3089a97` (41 files, +3854/-188). Already merged, so this lists follow-up fixes.
One read of the diff, host tests and one iOS compile. Nothing was run on a phone or a simulator: findings marked
"code reading" follow from the code and were not seen on screen. No engineer's report was supplied, so there were no claims to check.

## Verdict

**Merge after fixes** (for code already on `main`: no revert, fix forward). No blocker. Fix majors 1-3 before the next
build that people use; major 4 is for whoever merges PR #5 or Live.

Checks on 3089a97 in a scratch worktree (removed): `:feature:tab:main:testAndroidHostTest` 47 passed,
`:feature:root:testAndroidHostTest` 4 passed, `:sharedUI:compileKotlinIosSimulatorArm64` successful.
No UI test covers the bar, its scroll state, gestures or insets.

## Major

### 1. The typed search query is written to disk on iOS
- Where: `feature/tab/main/.../search/DefaultSearchComponent.kt:47-49`, `search/store/SearchStore.kt:37`; sink
  `shared/logic/src/nativeMain/.../StateKeeperUtils.kt` (`save`), called from `app/iosApp/iosApp/iOSApp.swift:28`.
- What: `Saved(active, query)` goes into the state keeper. On iOS that tree is encoded as plain JSON into the system's
  restoration archive, a file. The query holds names or message words. This is the only component state registered by
  hand in the app, so it is also the first user text in that archive. The wipe order (`06-storage.md` §6.6) has no step
  for the archive, so an Emergency wipe built to it would leave the query behind.
- On Android the query enters the Activity's saved instance state: it leaves the app process and is held by the
  system, but is not normally written to disk (no `persistableMode` use).
- Recent queries are fine: in memory only, not in `Saved`, and the store factory does not log.
- Test: open search, type "zebra", call `StateKeeperDispatcher.save()`, encode it as `save(coder)` does, and assert that
  the JSON has no "zebra". `SearchStoreTest.aRestoredSearchComesBackOpenWithItsResults` fixes the present behavior and must change.
- Direction: save only `active`, or nothing.

### 2. Scrolling search results hides the search field, and the tab bar can stay hidden after search closes
- Where: `shared/ui/.../common/FloatingTabBar.kt:251-252` (`shown`), `:189-202` (nested scroll);
  `screens/tab/main/MainTabContent.kt` (`LaunchedEffect(selected) { barState.show() }`).
- What (code reading): `shown = state.visible && (searchOpen || !keyboardUp)`. Open search only lifts the keyboard rule. After
  24 dp of downward scroll in the results, `hide()` runs and the field and its Close button slide off screen. The field
  keeps focus and the keyboard stays up, so typing goes into a field nobody sees.
- Second part: `show()` runs when search opens and on a tab change, not when search closes. A chat list that fits the
  screen can scroll while the keyboard is up. Scroll the results, then press back or open a result and come back: the
  list is at the top, cannot scroll, and the tab bar is missing until the user pulls down.
- Test: a Compose UI test with search open and 10 chats: swipe up, assert the field is displayed; close search, assert the tabs are displayed.

### 3. The floating bar selects the wrong tab in right-to-left layouts
- Where: `FloatingTabBar.kt:355-356` (`centerOf`, `nearest`), `:383-407` (tap), `:411-420` (slide), `:481` and `:598-604` (pill).
- What (code reading): the `Row` of tabs mirrors in RTL, but hit testing uses `position.x / slotPx` from the left edge and the pill
  uses plain `place`. In RTL a tap on the leftmost icon (Settings) opens Chats, and the pill is drawn away from the
  selected icon. Only the screen reader and keyboard paths pick the right tab.
- Reach: `AndroidManifest.xml:26` has `supportsRtl="true"`, so this hits any Android phone set to Arabic, Hebrew or
  Farsi, or with "Force RTL layout" on, although the app has only English and Russian strings. Material's bar, used before, mirrored correctly.
- Test: compose `FloatingTabBar` under `LocalLayoutDirection provides Rtl`, tap the center of the "Settings" node by
  touch, assert `onSelect(3)`.

### 4. PR #5 merges without text conflicts but breaks test compilation; Live has three conflicts
- PR #5 (`origin/feat/chat-protocol-extensions`): `git merge-tree` reports **no** conflicting files. But PR #5 changes
  `ChatRepository`: `sendText` gains `replyTo`, and `setReactions`, `deleteMessages`, `markRead` and `setTyping` are new
  and abstract. The fakes PR #7 added in `search/SearchComponentTest.kt:35-40` and `search/SearchStoreTest.kt:43-48`
  implement the old interface, so `:feature:tab:main` tests will not compile after the merge. Derived from the two diffs, not built.
- Live (`worktree-agent-ad6ff3bd3b223b3da`), conflicts in:
  - `feature/tab/main/.../panel/chats/DefaultChatsPanelComponent.kt` (constructor, navigation type, factory)
  - `feature/tab/main/src/commonTest/.../panel/ChatsPanelComponentTest.kt`
  - `shared/ui/.../screens/tab/chats/ChatsPanelContent.kt` (`selected` cast next to `search =`)

  Keep both sides: the `search` and the `live` factory, and the `Details.Chat` cast plus `search = component.search`.
- Test: after either merge run `:feature:tab:main:testAndroidHostTest` and the iOS compile, not only a merge check.

## Minor

5. **Reduce Transparency leaves blur on.** `common/HazeBand.kt:26-28` says iOS Reduce Transparency uses the wash alone, but
   nothing reads the setting, and Haze 2.2.0 always enables blur on iOS (`platformIsBlurEnabledByDefault() = true` in its
   skiko source). The bottom band and the Chats top band (`Frosted.kt:31`) stay blurred and translucent; only the pill and the small glass
   controls turn solid. Fix: `blurEnabled(!rememberReduceTransparency())`. Test: assert the style's `blurEnabled` is false with the flag on.
6. **Reduce Motion gaps.** `common/AppNavigationSuiteScaffold.kt` animates hide and show with its own fixed spring, so
   the bar or rail still slides when a chat opens. `common/AnimatedTabIcon.kt:191-195`: `snapTo(selected = true)` also
   snaps `fill`, so the documented 100 ms fade never shows. Test: both with `LocalReduceMotion` true and a manual clock.
7. **The back gesture jumps at its end.** `DefaultSearchComponent.kt`, `onCloseClicked` sets `backProgress` to 0 before
   closing, while the bar draws `foldTarget * (1 - backProgress)` (`FloatingTabBar.kt:260`). On release the field snaps back to
   full width and then closes; a cancelled gesture jumps instead of springing back, against the KDoc. Test: sample `fold` across commit; it must never grow.
8. **`openChat` on the Chats tab keeps search open.** `tab/DefaultTabComponent.kt`, `open()` closes search only when the tab
   changes. On one pane the chat would cover a search that still holds focus and the keyboard. Not reachable now (the only
   caller is on People), but it is the path a message notification would use. Test: open search on Chats, call `TabComponent.openChat`, assert search is closed in `SINGLE`.
9. **License record.** `AppNavigationSuiteScaffold.kt:1-22` keeps the Apache-2.0 header and states the changes: correct. Two
   gaps: the header names `org.jetbrains.compose.material3.adaptive:adaptive-navigation-suite`, but the artifact is
   `org.jetbrains.compose.material3:material3-adaptive-navigation-suite:1.13.0`; and `docs/licenses/dependency-audit.md` has no
   entry for this copied source (the audit is from 2026-12-11, before the merge). Add it to §1 and §3c. Apache-2.0 is compatible with GPLv3.
10. **People loses its scroll position after search.** `screens/tab/people/PeopleContent.kt`, `PeopleList` creates its list state
    inside `AnimatedContent`, which disposes it when search opens. Chats hoists the state and is right.
11. **Text and touch sizes.** The compact field is fixed at 48 dp (`BarSearch.kt`, `CompactSearchField`), so text can clip at the largest
    font sizes. Its clear button is 44 dp wide, under Android's 48 dp. The field sets `contentDescription` on an
    editable node, which can make TalkBack read the hint in place of the typed text; check on a device.
12. **A slow tap does nothing.** A press longer than 400 ms shows the name and keeps the current tab (`FloatingTabBar.kt:401-405`). It is the
    documented design, but it blocks users who press slowly, and the bar has no visible labels. Ask design whether release should select.
13. **Dead code and stale docs.** The Chats and People `onSearchChanged` and the store's `Search` intent have no UI caller now. `ChatsContent`'s
    KDoc still describes the sliding search bar. `AGENTS.md` still says the tabs use Material's `NavigationSuiteScaffold` and does not mention search (lead-only file).

## Checked, no finding

- **Component tree:** search is a child context of each panel component and leaves through `Output`; the factory is bound in
  `MainBindings` and implementations are `internal`. `active` in the store is an in-place state of the list, not a dialog
  or sheet, so I do not read it as a breach of the "dialog open" rule.
- **Back order:** the search callback is registered before `childPanels`, so on one pane back closes the profile, the chat, then search.
  In `DUAL`, Decompose's panels do not take back and search does. Opening a result closes search in `SINGLE` and keeps it in `DUAL`; both are tested.
- **Tabs for screen readers:** role, selected state and name are set, with the failed count on Outbox. The bar never hides with TalkBack or
  VoiceOver on. Tab slots are 72 x 56 dp, the search and Close circles 48 dp.
- **Insets at rest:** Chats, People, Outbox and Settings lists add the bar's 72 dp plus 16 dp; the New chat button and the snackbar follow
  the bar; open search rides above the keyboard. The New chat button is not shown by the real component yet, so only previews exercise it.
- **Dependencies:** none added. Haze 2.2.0 was already in `libs.versions.toml` and in the audit (Apache-2.0, compatible with GPLv3).
- **Ownership:** all 41 files are in `feature/`, `shared/ui` or `core/resources`, the app-engineer's area. Read from the file list;
  the hook compares with the current checkout, and its output listed only later or untracked files.

## Follow-up: PR #8 (majors 1-3), head e9905b3, 2026-12-13

Read by the lead, code only; nothing seen on a screen. **Verdict: merge.** CI is green on Android and iOS, and it merges without
conflicts into `main` with PR #5.

- **Major 1, fixed.** Only `active` is saved, under the new key `search.open`. Essenty's Json rejects unknown keys, so the old
  `{active, query}` entry under `search` is never read. Tests: the query is not restored; state of an earlier build is ignored.
- **Major 2, fixed.** `FloatingTabBarState.pinned` while search is open: scrolling does not hide the bar, and closing search shows it.
- **Major 3, fixed.** Touches are counted from the start edge; the pill, bubble and field use `placeRelative`. Tests cover the index, not the drawing.
- **Owed in the combined device run:** scroll search results and close search on a short list; taps, slide and pill with "Force RTL layout" on.
- Minors 5-13 are still open.
