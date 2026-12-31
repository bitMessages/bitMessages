# 12. Milestones

Each milestone is a vertical slice that runs on two real phones (Android + iPhone) and has a simulated-mesh
test. A module, table or packet type appears only in the milestone that needs it.

| # | Slice | New modules / tables | Exit criteria |
|---|---|---|---|
| M0 | Repository from the template, architecture docs | — | `testAndroidHostTest` green; docs reviewed |
| **M1** | **Two phones, one private text over BLE (GATT), stored, shown in the chat screen.** Raw mode (no Noise), debug builds only. | `:core:transport` (GATT, 1 link), `:core:mesh` (codec, 1 hop, dedup), `:core:vault` (identity keys), `:core:messaging` (send, receive, DELIVERY_ACK, `pending_ack`), `:core:testing`; tables `identity`, `peer`, `chat`, `message`, `outbox` (basic), `pending_ack`; `:feature:home` replaces the Note sample; `:feature:chat` minimal | A↔i both directions; Sending/Sent/Delivered shown; history survives restart; sim: 2 nodes, loss + duplicates, exactly once; release build has no raw mode |
| **M2** | **Noise XX on the same slice.** Onboarding (C1), minimal Settings | `:core:crypto`, `:core:protocol` (`SessionManager`, PEER_STATE); `setting`; hop ack LINK_ACK (ADR-028) | Vectors pass on JDK+BC and CryptoKit; cross-provider transcripts; lock icon; raw mode removed from all builds; device kill and Bluetooth runs recover in < 30 s |
| M3 | **Relay over hops.** Announces, `PeerDirectory`, multi-link `LinkManager` (roles, duplicates, backoff), battery profiles, C2 network chip and sheet, C6 People, C5 Live area (signed broadcast); delivery: replace the 1 s retry after a link drop with a wake-up on the peer's next reachability change; handshake resend over hops (ADR-030) | `:feature:people`, `:feature:live` | 7-hop chain in sim; 16-node budget test; 3-hop corridor on devices; duplicate links resolved |
| M4 | **Outbox.** Retries, expiry (24/48/72 h), Failed, Send again, C9 Outbox, read receipts, reactions, reply, message info, delete on this phone; Outbox retention: purge `DONE` rows (kept since M1) | `:feature:outbox`; `reaction`, `received_id` | Kill-at-any-point sim (500 runs) holds §8.3; partition 2 h and rejoin |
| M5 | **Verification and trust.** C7 profile, QR every 30 s, check code, safety number, favorite (mutual), block, LINK_BIND | `:feature:profile` | Mutual scan flow on devices; 2-hop confirm ignored; camera-refused path |
| M6 | **Groups.** C4, C8 New group, epoch key, signed roster, sender ratchet, Group Outbox with per-member acks, ciphertext sync | `outbox_member`, `group`, `group_member`, `group_cache` | 50-member sim (ADR-061), half out of range; removal → new epoch; old epoch 72 h |
| M7 | **Files and media over BLE (direct link only, ADR-023).** MediaPipeline, metadata strip + Kim check, blurhash offer, accept, chunks, pause/resume, hash confirm, albums, attachment sheet, avatar sharing; L2CAP multiplexer (ADR-021) | `:core:media`, `:feature:media`; `transfer` | 1 MB photo direct with a pause; metadata CI test; no ATT timeouts in 30 min of streaming |
| M8 | **Background.** Android FGS beyond the minimal service of M3 phase 2 (restarts), iOS background modes and restoration, `Locked` mode before first unlock, duty cycles, local notifications | — | Device matrix rows for background, locked, force-quit; battery budgets (§8.6) |
| M9 | **Emergency wipe.** C11, hold 3 s, app shortcut / quick action, resume marker | `:core:wipe`, `:feature:wipe` | Wipe in < 3 s on the matrix devices; kill during wipe resumes; C1 shows no trace |
| M10 | **Fast transfer** behind a flag: Wi-Fi Aware A-A and i-i, hotspot A-i; C13 after the technical test | `:feature:pairing` | 18 MB photo by fast transfer; BLE fallback; Android-iPhone Wi-Fi Aware stays off |
| M11 | **Database encryption** (ADR-006): SQLCipher behind `DatabaseDriverFactory`, no migration (test phones start anew), remove `-lsqlite3` | — | header check test; launch table and wipe tests; `cipher_version` check on iOS |
| **Beta gate** | — | — | M1-M9 and M11 done; Blue Falcon on a published release; device matrix green; no counter in §9.3 "must be zero" above zero in a 1 h 8-phone run |
| **1.0 gate** | — | — | External crypto review of the Noise sessions and the groups, its findings fixed or answered in public. Moved here from the beta gate by Ruslan, 2026-12-30. Until then the README, the whitepaper and the store texts do not claim an independent audit |
| M12 (after beta) | **Relayed file transfer**: file chunks over 2+ hops with per-hop size limits; needs a new ADR (replaces the v1 rule of ADR-023) | — | sim: relays' mesh latency stays within budget while a file passes |

M10 may ship after the first beta: the design already handles "Needs fast transfer".

## Pre-release items (Ruslan, 2026-12-11)

Due before the first store upload (TestFlight or Play). Not started yet:
1. **Real app icons on both platforms.** They replace the template placeholders: the KMP-wizard icon on iOS and
   the Android Studio robot on Android.
2. **An open-source licences screen or notices file in both apps.** It is generated from
   [the dependency audit](../licenses/dependency-audit.md): the Apache NOTICE files, the MIT, Bouncy Castle and
   BSD notices, and on iOS the notices of the libraries skiko links (Skia, HarfBuzz, ICU and others).
3. **Play Console: the foreground service type declaration** for `connectedDevice` (App content), with what the
   service does and the demo material Play asks for. Due before the first Play upload that contains the service.

## M3 decisions (Ruslan, 2026-12-11)

Plan: phase 1 the Live area over direct links, phase 2 link roles and the duplicate close (with the items below
and R5 as planned, moved here from M2), phase 3 relay over hops.

1. **Deviation: the 3-hop device corridor moves to before the beta gate.** The project allows two phones (iPhone
   16 Pro, Pixel 6a); a corridor needs four. M3's device criterion is one hop on the two phones plus the 7-hop and
   16-node sims; the corridor is run before the beta gate.
2. **Debug-only role override.** The duplicate rule keeps the link whose central has the lower `PeerId`, so with
   these two identities the iPhone is always the central. A switch in `core:debugtools` that stops one phone
   connecting as central lets the other-role paths (R5 as planned, priority on send with the Pixel central, the
   Pixel's scan while locked) be tested. Release builds cannot use it (the release checks guard debugtools).
3. **A minimal Android foreground service moves from M8 to phase 2, as its first item** (Ruslan, 2026-12-12),
   before the link tests. Without one, Android froze the app in the background and killed it ("Async binder space
   running out while frozen", Pixel 6a, 2026-12-11 21:49:53).
   - **Scope:** `MeshService` (§7.3), type `connectedDevice`; permissions `FOREGROUND_SERVICE` and
     `FOREGROUND_SERVICE_CONNECTED_DEVICE`; an ongoing notification.
   - **Start:** only when the mesh starts while the app is in the foreground and the BLE runtime permissions are
     granted (Android 14 throws `SecurityException` otherwise). **Stop:** mesh off or wipe.
   - A missing `POST_NOTIFICATIONS` permission must not crash it.
   - Not in this step: a restart after a kill or at boot. The rest of M8 stays in M8.
   - **Implemented 2026-12-12, not device-verified.** Left for later: `MeshRuntime.stop()` (mesh off, wipe), a future
     `RuntimeMode.Background` counted as running, and asking for `POST_NOTIFICATIONS` (with M8's notifications; until
     then Android 13+ hides the service's notification). For the combined run: 30 min in the background with the
     screen off without a freeze or kill and still receiving; gone after a kill; notification allowed and denied.
4. **Liveness** (Ruslan, 2026-12-12): while a hop ack is outstanding, a link closes after 10 s without an inbound
   frame, counted from the end of the write. An idle link keeps the 45 s limit until the battery profiles of phase 3.
   **Implemented 2026-12-13 (ADR-036, ADR-037), not device-verified.**
5. **Features first, one combined device run after them** (Ruslan, 2026-12-12). The per-feature device runs stop;
   reviews, host and iOS tests and the sims go on as before. Until the combined run, a feature counts as
   "implemented, not device-verified", and no milestone is marked done. The open rows of the PR #5 run
   (14-device-results.md) are part of the combined run.

## M3 notes from the M2 rerun (V3, block D, 2026-12-10)

Observations from block D on `e449c55` (Blue Falcon 3.8.2 with R7) that passed M2 but belong to M3's
multi-link `LinkManager` work (roles, duplicates, backoff). Details: 14-device-results.md, "M2 rerun (V3)".
The K8 deferred GATT server restart and the F6 duplicate churn are R9, not listed here.

1. **Role switch with no disruption.** While a Pixel-central link was up, the iPhone kept starting connects
   as central (10-40 s apart) until one completed and won the duplicate rule, so the Pixel became the
   peripheral. No text was lost. M3: decide whether a neighbor with a healthy link should keep trying the
   other role at all.
2. **Slow recoveries with the Pixel as peripheral.** Two informal drops took 16.3 s and 15.9 s
   (LinkDown to SessionUp), against 0.8-10.7 s in the D matrix. Measure the peripheral-side spread in M3.
3. **Kill-and-relaunch recoveries over 15 s.** K3 16.5 s, K7 15.2 s, K8 25.0 s from the Pixel's LinkDown.
   About 10-12 s of K3 and K7 is the kill-and-relaunch harness; the relaunched iPhone needs 3.5-3.9 s to
   LinkReady. Separate harness time from app time before setting an M3 budget.
4. **Peripheral hang-ups are always held on the Pixel 6a.** Every peripheral hang-up (11) answered
   `PeripheralDisconnectTimeoutException` after 5 s; one that takes effect was never seen. Harmless with R7,
   but the reopen and duplicate logic in M3 must assume the platform connection outlives our hang-up.
5. **Forced D6 is rarer under R7.** 3 of 6 forced attempts did not count: with our side ended at once, the
   iPhone's LINK_HELLO often arrives before any mesh frame. Revisit the ADR-031 item 1 fallback and the
   scenario F harness in M3.
