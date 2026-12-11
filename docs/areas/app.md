# app area notes

## Decisions
- 2026-12-11: Live nicknames are FSI/PDI-isolated in the mapper (isolated()), after the data layer stripped the sender's isolates; Model nickname fields carry the isolate, the initial uses the bare name.
- 2026-12-11: Live area storage = chat kind LIVE + message rows (Live.sq); message gained reply_to and sender_name (nickname of the announce at write time). sender = fingerprint (16 B) for Live rows. Home's chatSummaries lists kind PRIVATE only.
- 2026-12-11: Live retention (Ruslan): rows older than 1 day go in both modes (sweep at start and every 6 h); Clear on leave (default) clears on re-entering an area only after more than 5 min out (CLEAR_AFTER_OUT_MS), so the history stays readable out of the area and survives BLE gaps. Out-of-area time comes from persisted marks (live_left_at, live_in_area_at at most once a minute), never from the newest row. Setting row key live_history.
- 2026-12-11: Live message ids stay in live_seen for 30 min whatever the history setting (replay inside the mesh's ±15 min window). Received text and nicknames go through LiveDisplayText (no C0/C1, bidi embeddings/overrides/isolates; LRM/RLM/ALM kept; trimmed; empty text dropped, empty nickname = suffix).
- 2026-12-11: Live recording starts with the mesh runtime (DefaultIdentityRepository calls LiveRecording.start() before runtime.start()).
- 2026-12-11: The mesh seam for the Live area is core:data LiveSource (inArea StateFlow, verified incoming, broadcast). NoLiveSource is bound until messaging has one: Send stays off.
- 2026-12-11: C5 opens as details of the Chats panel (ChatsPanelComponent.Details is sealed: Chat or Live), from the Home Live area row.

## Pitfalls
- 2026-12-11: A zsh heredoc wrote raw invisible bidi characters into Kotlin sources; spell them as \uXXXX escapes and scan for them.
- 2026-12-11: A repository with an endless delay loop on an injected test dispatcher hangs runTest when a test fails before it is cancelled: close it in finally (DefaultLiveRepositoryTest.live).
- 2026-12-08: Compose 1.13.0 brings navigationevent 1.1.1. A focusable Popup (our DropdownMenus) crashes on Android when an edge back swipe dismisses it (V1B6/crash-a). shared/ui androidMain pins navigationevent 1.2.0 (b/515890298); DisconnectedBackInputTest guards it. Remove the pin when Compose brings 1.2.0+.
- 2026-12-08: Check navigationevent and activity versions after every Compose update: Popup and Dialog back handling go through navigationevent inputs since ui 1.10.
- 2026-12-09: Agent worktrees have no local.properties. Pass the SDK with ANDROID_HOME=<sdk.dir of the main checkout>; do not copy local.properties in.
- 2026-12-09: The native debug BuildMode compiles only with -Pbitmessage.debugTools=true (shared/logic build.gradle.kts). Without it, compileKotlinIosSimulatorArm64 checks nativeRelease and skips the debug wiring.
- 2026-12-09: A debug toggle follows the "drop" pattern: a DefaultMessaging method, an AppGraph forwarding fun ((messaging as? DefaultMessaging)?.x()), a DebugTools ctor lambda, and the lambda passed in both debug BuildMode files. Nothing goes in release source sets.

## Open items
- 2026-12-11: Open: Live nickname menu and Block need a PeerKey -> ChatId way (domain) and PeerRepository.block (M5); the Default keeps them closed.
- 2026-12-04: Open: TabComponent needs openChat(id) (bring Chats to front and open details) for People and for notifications in M8.
- 2026-12-04: Open: architecture tests (Konsist) for the component-tree rules in .claude/agents/app-engineer.md. Needs a lead decision to add the dependency.
