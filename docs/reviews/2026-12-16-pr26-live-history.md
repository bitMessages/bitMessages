# Review: PR #26, Live area history setting

Head `dbdd08d7`, against `origin/main`. One pass, 2026-12-16.

**Verdict: merge**, after the planned rebase on #25. No blocker or major finding.

## Findings

1. **Minor. The summary promises more than the app does.** `values/strings_settings.xml:45` and `values-ru:52`: "Live area cleared when you leave". The history is cleared only on the next entry into an area after more than 5 minutes out (`LiveRetention.onAreaEntered`); until then it stays readable, for up to a day or until the next sweep. Case: a user leaves, hands over the phone, and the messages are still there. The behavior is Ruslan's decision and the dialog already had similar wording, so this is a text question for him.
2. **Minor. System back on the open dialog has no test.** `DefaultChatsAndMediaComponent.kt` sets `handleBackButton = true`, but `ChatsAndMediaComponentTest` covers only OK, Cancel and dismiss. Test: with the dialog open, back closes only the dialog; a second back closes the page.
3. **Minor. Two writers for one row.** `LiveRetention.setHistory` (line 40) is now called only by tests; the app writes through `DefaultSettingsRepository.setLiveHistory`. Remove it, so the retention test uses the real write path.

## Checked

- **Domain:** only the approved change (`LiveHistory`, `liveHistory`, `setLiveHistory`), in its own commit `1dbc1f30` with the data code and fakes it needs to compile.
- **Storage:** key `live_history` and values `clear_on_leave` / `one_day` are unchanged. A test reads both old values, an unknown value and a missing row. The default is still `ClearOnLeave`.
- **Switching deletes nothing at once:** the setter only writes the row; tested in `SettingsRepositoryTest` and `LiveRetentionTest`.
- **Page:** only the Live area row; the three other Model fields are nullable and null, and the empty Delivery section is hidden.
- **Dialog:** a `ChildSlot` child of the page; the store holds no dialog state. The choice is written only on OK.
- **Panels:** a details page like Privacy; its back closes it (tested). The selected row on wide windows now works for every page.
- **Strings:** both new ones are in English and Russian.
- **Ownership:** `ownership.py` lists only `Settings.kt` in `core:domain`, which is approved.

## Rebase after #25

Five files conflict (trial merge):

- `feature/tab/main/.../panel/settings/DefaultSettingsPanelComponent.kt`
- `feature/tab/main/.../panel/settings/SettingsPanelComponent.kt`
- `feature/tab/main/src/commonTest/.../panel/SettingsPanelComponentTest.kt`
- `feature/tab/settings/.../di/SettingsBindings.kt`
- `shared/ui/.../screens/tab/settings/SettingsPanelContent.kt`

Git will not flag a sixth: `AboutComponentTest.kt` (new in #25) has a `SettingsRepository` fake without `liveHistory` and `setLiveHistory`, so the tests of `feature:tab:settings` will not compile until they are added. Both `strings_settings.xml` files merge cleanly.

## Ran and read

- **Ran:** host tests of `core:data` (53), `core:domain` (14), `feature:tab:settings` (17), `feature:tab:main` (56), `feature:root` (7), `sharedUI` (21), `sharedLogic` (23), no failures; `:sharedUI:compileKotlinIosSimulatorArm64` passed (the PR had not run it); the trial merge.
- **Only read:** the UI. No device run. `assembleDebug` and `checkNoKotlinRandom` not repeated.

PR #26: merge
