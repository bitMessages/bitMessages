# Review: PR 29, the wipe screen says that Saved messages stay

Diff: `origin/main...refs/review/pr29` (head `7ce3b8f2`, 7 files, +146 -15). Reviewed by the lead, 2026-12-16. One pass, read only.

**Verdict: merge** once CI iOS is green. No blocking findings.

- It does what finding 5 of the PR 18 review asked for: with "Also erase Saved messages" off, the ready frame no longer asks
  "Erase everything?" and says that Saved messages usually stay and can show who the user talks to. "Usually" matches ADR-052 rule 3.
- `keepsSaved` is only for the text. The wipe still reads the choice itself, so this screen can't change what is erased.
- Erase stays the default and the fallback: before the choice is read, when reading fails, and without an app graph. The three tests
  cover these cases and the switch changing during a hold.
- The component still works without a graph (`wipeComponentFactory(service)`, `eraseSaved = null`), so a failed resumed wipe does not
  touch the database.

**Next to the fix for the saved state after a wipe** (`fix/launch-state-after-wipe`): no shared files, no merge conflict. Either order works.

Not run: the app on a screen, TalkBack or VoiceOver (device items are in the PR).
