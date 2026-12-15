# Review: PR 11, voice notes on the phone (package C)

Judged against its own merge base `3567a5b` (17 commits behind main). The merge conflict with PR 13 in
`shared/logic/build.gradle.kts` must keep both `core.wipe` and `core.audio`. Format per ADR-040 (branch
`docs/adr-039-040-wipe-voice`).

**Verdict: merge after fixes** (findings 1-4).

## Findings

1. **Major (required by ADR-040). `core/audio/.../VoiceFormat.kt:7-13`: no `VoiceCodec`.** ADR-040 puts one stable
   codec id next to `VoiceFormat` (`1` = AAC-LC in MPEG-4, `0` invalid, other values reserved). The FILE_OFFER of M7
   reads it from there. Today the format exists only as constants and the platform recorder settings, so M7 would
   invent the id itself. Add, for example, `enum class VoiceCodec(val id: Int) { AacLcMp4(1); companion object { fun
   of(id: Int): VoiceCodec? } }`, with `VoiceFormat.CODEC = VoiceCodec.AacLcMp4`. Test: `of(1)` is AacLcMp4, `of(0)`
   and `of(2)` are null, and the ids are unique.
2. **Major. `feature/chat/build.gradle.kts:5-10`: a feature depends on a core implementation module.** AGENTS.md:
   "`feature → core:domain`"; a feature sees interfaces, not a platform module. `feature:chat` now compiles against
   `core:audio`, which also holds the MediaRecorder / AVAudioRecorder code. Either the recorder, player, joiner,
   microphone and drafts interfaces go to `core:domain` (lead) and `core:audio` stays an implementation module bound
   from the graph, or the lead records the exception in an ADR. `core/audio/` is also in no area of
   `.claude/ownership.json`, and `settings.gradle.kts` is lead-only (`ownership.py`: 20 files outside app-engineer).
3. **Major. `NativeMicrophoneAccess.kt:23`, `NativeAudioBindings.kt`: microphone APIs ship in the iOS release.** The
   claim "nothing of the mic reaches release" holds for the permission strings, not for the code. `ChatBindings` binds
   the recorder in `commonMain`, so the release binary links `AVAudioRecorder` and
   `AVAudioSession.requestRecordPermission` without `NSMicrophoneUsageDescription`. App Store processing flags exactly
   that (ITMS-90683, missing purpose string). Failure case: the next TestFlight upload is rejected or flagged. Fix: bind
   no-op `AudioRecorder` / `MicrophoneAccess` in release, the way `core:debugtools` is kept out, until the mic is
   enabled. Or confirm on one TestFlight upload before the merge.
4. **Major (cross-PR). The drafts and the wipe.** `noBackupFilesDir/voice-drafts` (Android) and `Application
   Support/voice-drafts` (iOS) are not in PR 13's wipe folders. `VoiceDrafts` deletes leftovers only at the first
   `newPath()` of a process (`VoiceDrafts.kt:14-18`). A draft left by a kill therefore stays until the user records
   again, possibly forever, and it survives an emergency wipe. Fix: clean the drafts at app start (or from the graph's
   first use), and add the folder to the wipe's list in whichever PR merges second. Test: a file in the folder, a new
   `VoiceDrafts`, no recording; after start the folder is empty.
5. **Minor. `AndroidAudioRecorder.kt:39-50`: metadata the platform adds.** Our code sets no location, which is right.
   But Android's MPEG4Writer writes `com.android.version` (the OS release) during a real-time recording. If the
   build's `media.recorder.show_manufacturer_and_model` is true (some OEM builds), it also writes the manufacturer and
   the model. That is a device name in the file. A note with one part is not remuxed. Before M7 sends files: always
   pass the note through `MediaMuxer` (which does not add device metadata), or strip `udta`/`meta`. Add an ffprobe
   check of both phones' files to the device checklist, which already asks for one.
6. **Minor. `verifyReleaseHasNoMicrophone` (`app/androidApp/build.gradle.kts`, the end of the file).** It really
   runs on `assembleRelease`. CI's `verifyReleaseApkHasNoDebugTools` depends on that task, and fastlane runs
   `assembleRelease` after `bundleRelease`, before the upload. A `bundleRelease` on its own (Android Studio, a future
   lane) is not checked. Hook it on `bundleRelease` too, or on the merged-manifest task. It reads the pbxproj and the
   Info.plist from the Android job only; an Xcode-only release build does not run it.
7. **Minor. `NativeAudioRecorder.kt:21-27`, `NativeAudioPlayer.kt:12-14`: the audio session is never deactivated.**
   After recording or playback the session stays active in PlayAndRecord, so music from another app does not resume.
   Call `setActive(false, withOptions: NotifyOthersOnDeactivation)` in `end()` and `stop()`.
8. **Minor. `NativeAudioJoiner.kt:31`: a cancelled export can still write.** `cancelExport()` is asynchronous. The
   component deletes `target` in its `finally`, but the export can create the file after that, which leaves an orphan
   until the next cleanup. Delete again in the completion handler when the status is not Completed.

## Checked, no finding
- Joins lose at most the new part. A failed `recorder.stop()` rolls back the new part only. A failed join deletes the
  target and the last part and keeps the reviewed file. After a successful join, `parts` has one file, so it is never
  more than two.
- Every exit path of the component deletes its files: Cancel, Delete, slide to cancel, the 200 ms tap, `finish`,
  `release` on destroy, and a cancelled join. Only `Output.Sent.file` leaves. Paths are never logged.
- Interruptions: a call or focus loss, a route change or becoming noisy, a recorder error, and the background
  (`doOnStop`) all stop into review and keep the part. In Holding they discard it.
- Storage: app-private and excluded from backup on both platforms; names come from `RandomBytes`.
- Component tree unchanged. The recorder is bound in `ChatBindings`, but `DefaultChatComponent` does not open it, and
  the composer stays `Voice.NotAvailable`.

## Re-review of the fixes (2026-12-15, lead, head cb3d28f)
Ruslan confirmed AAC-LC `.m4a`, and the hold is lifted. Read from the diff: ccd569f, f8296b4, 348efa4 and cb3d28f. CI is
green on Android and iOS. No local run.

**Verdict: merge after one rebase step.** (Corrected the same day: Ruslan merged PR 11 first, so PR 13 added the
voice-drafts folders instead, in 32c942e.) Originally: PR 13 merges first, so this PR adds the voice-drafts folders
(`noBackupFilesDir/voice-drafts`, `Application Support/voice-drafts`) to the wipe's file list, with a line in
`WipeStepsTest`, when it is brought up to main.

1. **Finding 1, fixed.** `VoiceCodec` in `core:domain` with stable ids (1 = AAC-LC in MPEG-4). `of()` reads 0 and an
   unknown id as null, `VoiceFormat.CODEC` points to it, and a test pins id 1 and the unknown case.
2. **Finding 2, fixed.** The interfaces moved to `core:domain/audio` (ADR-040's module rule), and `feature:chat` no
   longer depends on `core:audio`.
3. **Finding 3, fixed.** Apple builds without the debug tools take `src/nativeRelease`, which binds do-nothing parts and
   links no `core:audio`. The release-framework scan now also fails on `AVAudioRecorder` and `requestRecordPermission`.
   Minor: the switch is the debug-tools property, so an iOS debug build without that property also has no recorder.
   Fine while the microphone is off.
4. **Finding 4, half fixed.** Drafts a kill left behind are cleaned when the graph is made, on both platforms; the wipe
   part is the rebase step above. Minor: that cleanup is file I/O on the main thread at launch, which is acceptable for
   one small folder.
5. **Minors of the first round** (Android file metadata, `bundleRelease` without the microphone check, the iOS audio
   session left active, an orphan file after a cancelled iOS join): not addressed. They are fine to do with M7, when
   notes are sent, but the metadata point must be done before the first note leaves a phone.
