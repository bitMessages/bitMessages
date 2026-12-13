# app area notes

## Decisions
- 2026-12-12: MeshService (M3 item 2.0): MeshServiceController (shared/logic androidMain, host-tested) decides, MeshServiceHost (androidApp) feeds it, MeshService stays thin. Tests of Android-only logic live in shared/logic: androidApp has no test source set, and CI runs testAndroidHostTest.

## Pitfalls
- 2026-12-08: Compose 1.13.0 brings navigationevent 1.1.1. A focusable Popup (our DropdownMenus) crashes on Android when an edge back swipe dismisses it (V1B6/crash-a). shared/ui androidMain pins navigationevent 1.2.0 (b/515890298); DisconnectedBackInputTest guards it. Remove the pin when Compose brings 1.2.0+.
- 2026-12-08: Check navigationevent and activity versions after every Compose update: Popup and Dialog back handling go through navigationevent inputs since ui 1.10.
- 2026-12-09: Agent worktrees have no local.properties. Pass the SDK with ANDROID_HOME=<sdk.dir of the main checkout>; do not copy local.properties in.
- 2026-12-09: The native debug BuildMode compiles only with -Pbitmessage.debugTools=true (shared/logic build.gradle.kts). Without it, compileKotlinIosSimulatorArm64 checks nativeRelease and skips the debug wiring.
- 2026-12-09: A debug toggle follows the "drop" pattern: a DefaultMessaging method, an AppGraph forwarding fun ((messaging as? DefaultMessaging)?.x()), a DebugTools ctor lambda, and the lambda passed in both debug BuildMode files. Nothing goes in release source sets.
- 2026-12-12: Never stop a foreground service between startForegroundService and its startForeground: the system crashes the app. MeshServiceHost lets onStartCommand go to the foreground first and stop after.

## Open items
- 2026-12-04: Open: TabComponent needs openChat(id) (bring Chats to front and open details) for People and for notifications in M8.
- 2026-12-04: Open: architecture tests (Konsist) for the component-tree rules in .claude/agents/app-engineer.md. Needs a lead decision to add the dependency.
