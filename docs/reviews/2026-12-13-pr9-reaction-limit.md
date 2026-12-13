# Review: PR #9, why a 9th reaction is refused (package B)

Head `9185109`, base `main`. Reviewed by the lead from the diff on 2026-12-13; nothing was run locally, the author
could not run anything either, so the tests and builds come from CI.

**Verdict: merge when CI is green on both platforms.** No finding blocks it.

Checked:
- The three entry points (quick row, emoji picker, the peer's chip) share one refusal in `ChatStoreFactory.toggleReaction`; removing one of yours passes before the limit check.
- The reason is an MVIKotlin label mapped to `ChatComponent.notices`, not state: it does not come back after a rotation, a restore or a reopened chat. Tested with a retained store.
- Repeated taps while the snackbar shows are dropped. Opening another chat cancels it.
- The number comes from `MessageReactions.MAX_PER_PERSON`; the Russian plural forms are right for any count.
- Only `feature/chat`, `ChatContent.kt` and the chat strings changed. The off-limits list is respected.

For the combined device run (from the PR): the snackbar's place above the composer and the keyboard, VoiceOver and TalkBack reading it, and fast taps.
