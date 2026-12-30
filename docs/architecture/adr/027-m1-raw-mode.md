# ADR-027: The M1 slice without Noise (raw mode)

Status: **Decided** by the developer (M1, 2026-11-27) · **removed in M2** (2026-12-01): 0x1F RAW and `RawSessionLayer` are gone, every build uses Noise (`:core:protocol`); the device-test deep links live on in the debug-only `:core:debugtools`, which the release checks now guard; peers come from Established sessions ([ADR-029](029-identity-in-handshake.md))

## Context
M1 sends one private text over BLE without Noise ("raw mode, debug builds only"). M1 has no `:core:crypto`
(M2) and no announces (M3). The architecture did not say which packet carries a plaintext inner payload, where
the M1 identity comes from, how a peer and its chat appear without announces, or what a release build does.

## Decisions
| Question | Decision |
|---|---|
| Packet for plaintext inner payloads | New debug-only type **0x1F RAW**: directed, unsigned, payload = the inner payload (code byte + TLV, §5.5) that Noise will seal in M2. Only `:core:rawmode` handles it; a release build has no handler and drops it as an unknown type. |
| Identity | `KeyVault.createIdentity()` makes 8 random bytes, the `PeerId`. No keys exist in M1. M2 derives the `PeerId` from the fingerprint (ADR-018); test phones reset at M2. |
| Peers and chats | A link that reaches Ready (LINK_HELLO `peerIdHint`) creates the `peer` row and its private `chat`. Until nicknames arrive with announces (M3), the Home row reads "Peer 3F2A" (first 2 bytes of the `PeerId`, hex). |
| Release build | Compiles without raw mode. There is no session layer, so messages stay Queued ("no secure session"). Build checks: the Android release APK must not contain `:core:rawmode` classes; the iOS framework is built with raw mode only for the Xcode Debug configuration, and a Release build with raw mode fails. |

## Consequences
- 0x1F RAW and the random `PeerId` are removed in M2; nothing else depends on them.
- The session seam (`SessionLayer` in `:core:messaging`) is what `:core:protocol` implements in M2.
- Unauthenticated `peerIdHint` names the peer in M1; anyone in range can claim any id. Debug builds only.

## Cutoff for in-place schema changes (added 2026-12-01)
M1 and M2 changed the database schema in place, because only the developer's two test phones ran the app and
they are reset at each milestone. That stops with the first build that any other tester installs (TestFlight,
the Play internal track, or a sideloaded APK on a third phone):
- from that build on, every schema change is a numbered SQLDelight migration (`.sqm`), and the schema of every
  released build is kept (`src/commonMain/sqldelight/databases/<version>.db`);
- `verifyMigrations = true` is set in the SQLDelight convention plugin and its verify-migration task runs in CI;
  a pull request whose migrations do not produce the current schema fails;
- the release lanes refuse a build whose database version has no migration path from the previous release.

## Cutoff moved forward: numbered migrations from now on (Ruslan, 2026-12-11)
The cutoff above now applies, before any outside tester build. Two branches changed the schema at the same time:
PR #5 brought numbered migrations, and the Live area branch still changed the schema in place. Either merge order
would break the test phones, and resetting them loses both identities. So:
- **Baseline:** schema version 1 is the schema on `main` at `f38d6ff`. It is kept as
  `core/database/src/commonMain/sqldelight/databases/1.db`.
- **Check:** `verifyMigrations` is on in the SQLDelight convention plugin. CI runs `verifySqlDelightMigration`
  before the host tests, and it fails when the migrations do not turn every kept `.db` into the current schema.
- **Order:** PR #5 merges first with `1.sqm`-`4.sqm`, giving version 5. The Live area branch then moves its
  changes into `5.sqm`, reuses PR #5's `message.reply_to`, and adds a test that upgrades from PR #5's schema.
- **No more in-place changes:** a branch never edits a table without a migration, and test phones are upgraded,
  never reset.
- **Kept schemas:** the schema of each released build is kept as `<version>.db`. The release-lane check from the
  section above comes with the first outside build.

## Amendment (2026-12-29, Ruslan): the one reset, together with the encryption
All migrations are deleted and the schema starts again at version 1 when the encrypted database lands (ADR-006, amendment). At the beta everybody is new, and the test
phones start anew then. After the beta the rule above holds without exception: every change is a numbered migration with a test, and nothing is reset.
