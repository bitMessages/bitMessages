# Parallel work for the cloud agent (from the lead, 2026-12-13)

Three self-contained packages that can run while the team builds M3 phase 3 (relay). Work from the latest GitHub
`main`: one branch and **one pull request per package**, one logical change per commit. The lead reviews each PR once;
then you fix the findings. Leave the PR open; do not merge it.

| # | Package | Size | Depends on |
|---|---|---|---|
| A | A clear screen when the database is newer than the app | medium | nothing |
| B | A visible reason when the 9th reaction is refused | small | nothing |
| C | Voice notes, on-device part: record, review, play | large | nothing; not shown in the app yet |

Start with A and B. All three are independent of each other.

**Not here: the PR #7 review points.** They are task 1 of `docs/drafts/handoff-2026-12-13-app-tasks.md`. Whoever takes
that file does them; doing them here too would cause conflicts in the same files.

## Off limits for all three

- `core/transport`, `core/mesh`, `core/protocol`, `core/messaging`, `core/crypto`, `core/vault`, `core/testing`,
  `core/debugtools`: phase 3 changes them.
- `gradle/libs.versions.toml` (so no new dependencies), `build-logic`, `docs/drafts`, `docs/architecture`, `AGENTS.md`,
  `CLAUDE.md`, `.claude`. Write ADR or doc text in the PR description; the lead adds it. A new ADR takes a number from 050 up (the lead keeps the numbers below 050).
- The Chats list: `feature/tab/chats`, `shared/ui/.../screens/tab/chats`, `shared/ui/.../screens/tab/main`, until tasks
  1, 2 and 6 of the handoff are merged.
- `.sq` and `.sqm` files. Schema 7 is reserved for the handoff's task 2. No package here needs a schema change.
- Anything else outside a package's "may touch" list: stop and ask in the PR.

## Every PR

- Read `AGENTS.md` and the named contract first. Use the existing design previews; do not redesign.
- User-visible text in English only (`CONTRIBUTING.md`, "Texts and translations"). Never log message text, names, keys, audio or file paths.
- Run and report, with failures and whatever was not run: host tests of each changed module,
  `:sharedLogic:testAndroidHostTest`, `:androidApp:assembleDebug`, `:sharedUI:compileKotlinIosSimulatorArm64`,
  `checkNoKotlinRandom`. If the cloud machine is not a Mac, say so: the iOS checks then come from CI.
- Mark it "implemented, not device-verified". There are no phone runs; list what the combined run should check.
- Rebase on `main` before asking for the review.

---

## A. A clear screen when the database is newer than the app

**Goal.** Installing an older build over a newer database crashes at launch ("Can't downgrade database"). It should
show one screen instead: the data comes from a newer version of the app, nothing was deleted, update the app.

**Behaviour**
- The check runs before the app graph, the identity or the mesh service uses the database. On this screen nothing
  else starts: no Bluetooth, no foreground service, no deep links.
- **Nothing is deleted, migrated, renamed or written**, and the screen offers no reset. Opening the app again
  after an update works normally, with all the data.
- It reads only the schema version (`PRAGMA user_version`) and compares it with `AppDatabase.Schema.version`. Open the
  file so that the platform helper cannot run its upgrade or downgrade step, and close it before the real driver opens.
- No database file yet is the normal first launch; the check must not create one. An equal or older version goes on as today.
  A file that cannot be read is a different problem: keep today's behaviour, and do not call it "newer".
- Suggested text: "Update BitMessage" / "Your messages were saved by a newer version of the app. Nothing was deleted.
  Install the latest version to open them." No button, because there is no store link yet.

**May touch:** `core/database` (`driver/` and its tests only), `shared/logic`, `feature/root` only if the screen needs
it, `shared/ui` (a new screen and the entry points), `app/androidApp`, `app/iosApp`, `core/resources` (new strings file).

**Acceptance tests**
- A database one version newer gives the new result, and the file's bytes are the same before and after.
- Equal version, older version (still migrates), missing file (not created), unreadable file.
- With a newer database the app graph is not created, and neither the root component nor `MeshServiceController`
  starts. Host-test it on Android; compile and test the native side in `core/database`'s native tests.
- Recreating the Activity on this screen does not crash.

**How it plugs into main.** A new case in `DriverResult` (or a small check next to the factory), read by
`BitMessageApplication` / `MainActivity` and by `AppRoot` / `IosApp` before they create the graph. Explain the choice in
the PR: the start-up path is reviewed like a component-tree change.

---

## B. A visible reason when the 9th reaction is refused

**Goal.** A person can put at most 8 different emoji on one message (`MessageReactions.MAX_PER_PERSON`). Today the 9th
tap does nothing and looks broken. Say why.

**Behaviour**
- The refusal is in `ChatStoreFactory.toggleReaction`. It publishes a one-off event and the chat shows a short
  message: "You can add up to 8 reactions to a message." / "Можно поставить не больше 8 реакций на сообщение."
  Take the number from the constant.
- It covers every way to add one: the quick row, the emoji picker and a tap on the peer's chip. Removing one of yours always works.
- Repeated taps do not queue up several messages. It does not come back after a rotation or on reopening the chat. Screen readers announce it.
- The limit itself does not change.

**May touch:** `feature/chat`, `shared/ui/.../screens/chat`, `shared/ui/.../ui/common` only for a reusable snackbar host,
`core/resources` (the chat strings).

**Acceptance tests**
- Store: at 8, a new emoji publishes one refusal and does not call `setReactions`; one of yours is removed; at 7 it is added.
- Component: the refusal from each of the three entry points; not repeated after the state is restored.
- A preview in light and dark.

**How it plugs into main.** An MVIKotlin `Label` (or an equivalent one-off in the component's contract) that `ChatContent` shows. The
handoff's task 5 (Forward) also edits `feature/chat`; the second of the two to finish rebases.

---

## C. Voice notes, on-device part: record, review, play

**Goal.** Everything a voice note needs on one phone, ready for the day files can be sent (M7): record, pause, record
more, review, play, delete. **Not sending.** ADR-017 keeps the mic disabled until after the beta, and this package
does not change that.

**Input.** The contract and UI exist: `VoiceRecorderComponent` (phases, limits, gestures), `VoiceRecorder.kt`,
`VoiceBubble.kt`. Ruslan's design document of 2026-12-11 is **not in the repository**; he gives it to you. Where it
decides something (codec, bit rate, size), follow it and quote the decision in the PR. If it contradicts the contract or
an ADR (017, 014 and 023), stop and ask.

**Behaviour**
- Platform APIs only: `MediaRecorder` / `MediaPlayer` on Android (minimum API 29), `AVAudioRecorder` / `AVAudioPlayer`
  on iOS. The two phones must be able to play each other's files: name the container and codec in the PR.
- 60 s at most, the timer warns from 50 s, one level per 100 ms. Reaching 60 s stops into review; it never sends by itself.
- Record more appends to the same note. If the platform cannot append, keep parts and join them, and say how.
- The file is in app-private storage that is not backed up, under a random name from `RandomBytes`. Cancel, delete and leaving
  the screen delete it; files left by a crash are deleted at the next start. No location or device name in the metadata.
- Going to the background, a call, another app taking audio or an unplugged headset stops recording into review and loses nothing.
- Microphone permission: asked only on the first hold; a refusal says where to allow it. Because the mic is disabled, **do not add** the
  Android permission or the iOS usage text to the shipped apps yet. Put both, ready to paste, in the PR.

**May touch:** a new module `core/audio` (the lead approves the one `include` line in `settings.gradle.kts`; `local.kotlin.multiplatform`
plus Metro as in `core/vault`), `feature/chat/.../voice`, `shared/ui/.../screens/chat/voice`, `VoiceBubble.kt`, `core/resources`.

**Acceptance tests**
- The recorder behind an interface with a fake: every phase change, the 60 s stop, the 50 s warning, cancel by slide, lock,
  record more, play and seek, an interruption, no permission, a failed start. No real time in the tests.
- The file is deleted on cancel, delete, screen close and at the next start; two fast taps make no recording.
- Levels stay in 0..1 and have one bar per 100 ms, also after record more.
- A check that release builds have no microphone permission and the composer's mic is still disabled.

**How it plugs into main.** `core/audio` exposes a recorder and a player and binds them in its own `di/AudioBindings`.
`DefaultVoiceRecorderComponent` is bound in `ChatBindings`, but `DefaultChatComponent` does not open it. `Output.Sent`
must also name the recorded file, so extend it; M7 then turns that into a file offer. Include the draft text
of the voice ADR (codec, size, limits) in the PR description.
