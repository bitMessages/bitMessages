# ADR-006: Database encryption, deferred

Status: Accepted (deferral is a fixed decision) · timing **Decided** by the developer: M11, before the beta · 2026-11-27 ·
**amended 2026-12-29** (end of this file): how M11 is built. The migration plan and "Known trap" above it are history.

## Context
Fixed: plain SQLDelight now (template driver); encryption after the BLE mesh is stable; the driver is created
behind one interface in `:core:database` so that a switch to `io.github.yet300:sqlcipher-driver` changes one
place. **Rule: the app is not released to real users before encryption is on.**

## Decision (fixed part)
- `DatabaseDriverFactory.create(key: DatabaseKey?)` (§2.7) replaces the template's `SqlDriverFactory`.
  Android and native implementations are the only code that names a driver class.
- Secrets never go into the database in this phase (keys stay in KeyVault), so the later migration does not
  move secrets.

## Migration plan (plaintext → SQLCipher)
| Step | Action | Rollback |
|---|---|---|
| 1 | Key source: 32 random bytes from `SecureRandom`, stored in KeyVault (`AfterFirstUnlockThisDeviceOnly`), used as a raw key `x'…'` (no PBKDF2 on every open) | key unused until step 5 |
| 2 | Write `migrate.marker`; open plaintext DB with the SQLCipher driver and no key | delete marker |
| 3 | `ATTACH 'app.enc.db' AS enc KEY "x'…'"; SELECT sqlcipher_export('enc'); PRAGMA enc.user_version = <v>; DETACH` | delete `app.enc.db` |
| 4 | Verify: open `app.enc.db` with key; `PRAGMA cipher_version` non-empty; `PRAGMA integrity_check` = ok; row counts per table equal | delete `app.enc.db`, keep plaintext |
| 5 | Atomic rename: `app.db` → `app.plain.bak`, `app.enc.db` → `app.db` | rename back |
| 6 | Next successful open: delete `app.plain.bak` (and its -wal/-shm), remove marker | — |

The migration runs at launch, before the runtime starts, and resumes from the marker after a kill. Order of
work: M11, after wipe (M9), before the first beta.

## Known trap (record only, no change in this phase)
The template links the system SQLite: `linkerOpts("-lsqlite3")` in
`build-logic/convention/.../SqlDelightConventionPlugin.kt` and `OTHER_LDFLAGS = $(inherited) -lsqlite3` in
`app/iosApp/Configuration/Config.xcconfig`. With SQLCipher also linked, the `sqlite3_*` symbols can resolve to
the system library; `PRAGMA key` is then a silent no-op and the database stays **unencrypted on iOS**.
At M11: remove both flags, link SQLCipher only, and refuse to open the database when `PRAGMA cipher_version`
returns nothing (runtime check + test that the file header is not `SQLite format 3`).

## Timing options (decided: A)
| Option | Pros | Cons |
|---|---|---|
| A. M11, after the mesh is stable, before beta (recommended) | mesh work is not slowed by cipher issues; one migration path tested on real data | test phones hold plaintext until M11 |
| B. Now (M1) | no plaintext phase; no migration needed | fixed decision says deferred; driver issues mix with mesh bring-up |
| C. After beta | — | violates the release rule; not allowed |

## Consequences
Plaintext test databases on development phones; the risk is listed in [11-risks.md](../11-risks.md) #7.
Flash storage cannot be securely overwritten: deleting `app.plain.bak` is best effort.

## Amendment (2026-12-29): how M11 is built
Facts and measurements: [draft](../../drafts/2026-12-29-m11-database-encryption.md). Ruslan decided 1, 2, 6 and 10; the rest is the lead's. The draft measured
his library; what it says of SQLCipher holds, what it proposes about the library does not.

1. **No migration.** Only our test phones have a plaintext database. They start anew: chats, groups and identity on them are lost. A plaintext `app.db` is treated as a
   database that cannot be opened (6). The plan above is not built; it could destroy the database (a plaintext `-wal` beside the encrypted file) or lose it (a kill between its two renames).
2. **The driver is ours, from the ground up, in `core:database`** (Ruslan, 2026-12-29; it replaces `io.github.yet300:sqlcipher-driver` in this ADR). SQLCipher **4.22.0 or newer**, one version on
   both platforms. Android: Zetetic's own `net.zetetic:sqlcipher-android` (BSD-style). Apple: Zetetic's source as one C file in the repository, with a script that makes it from the tagged release and
   the hashes of both; Gradle compiles it with the clang of Xcode and a cinterop puts it into the klib. No prebuilt binary, no download in a build. SQLDelight's native driver works over its `sqlite3_*` symbols.
3. **The key:** 32 bytes from `RandomBytes`, raw (`x'<64 hex>'`), no salt of ours, no plaintext header. In a KSafe store of its own, `database`, readable after the first unlock, this device
   only. It is never logged, also not inside the text of an SQL error.
4. **At launch,** after an unfinished wipe and before the graph:

   | Found | Then |
   |---|---|
   | no `app.db` | take the key or make one, store it, then create the database |
   | encrypted, the key is there | open; `cipher_version` must not be empty; then the version check |
   | encrypted, the key store is locked or refuses for now | try again; no new key, no new file |
   | encrypted, no key, a damaged key or a wrong one | the screen of 6. **Never a new key over a file that is there** |
   | plaintext | the screen of 6 |

   The first 16 bytes of the file tell plaintext from encrypted.
5. **The wipe** destroys the store `database` before the identity, and checks that it is gone: this is the crypto-erase of ADR-039. Wiped again after a kill, `app.db` with an *absent* key means
   that the copy of Saved messages was made already: it stays as it is. Locked or damaged is not absent. The next database gets a new key.
6. **"Your messages can't be opened on this phone"** offers "Try again" and "Erase and start over", nothing else. It says that the messages cannot be recovered. Erase is the emergency wipe with its hold.
7. **The link on iOS:** `-lsqlite3` goes from every place (the convention plugin, SQLDelight's `linkSqlite`, `core/{data,mesh,messaging,testing}`, `Config.xcconfig`). A build check fails when the
   app links `libsqlite3`. With both libraries the order decides, and `PRAGMA key` can do nothing without an error.
8. **Android:** `synchronous` is FULL as on iOS (ADR-009: on disk before the radio).
9. **Host tests** stay on plain JDBC SQLite; encryption is tested on the simulator and by `check-minified.sh` on the emulator. No new test library.
10. **The migrations are deleted and the schema starts at version 1** (the one reset that ADR-027 allows before the beta). It lands together with the encryption, never before it: a phone
   with a plaintext database of version 20 then gets the screen of 6 and not "Update". From the first beta on every change of the schema is a migration with a test again.

11. **Damage found later** (2026-12-30). SQLite's codes for damage are only a sign: a check that reads the file (`quick_check`; SQLCipher compares the HMAC of each page it reads; `cipher_integrity_check` does not see the log and cannot be stopped) decides, after a
   second read 5 s later or three that find nothing while the error stays. An I/O error, no memory or a lock is never damage. Then the whole app stops and shows a screen of its own with "Try again" and "Erase and
   start over". No repair: a repaired file can lack messages without a word. The app writes nothing to the file or beside it, so after a restart it opens until a query meets the page again.
   500 MB take about 10 s a read on the emulator; the app can write meanwhile.

**Consequence:** a build from before M11, installed over a newer one on Android, replaces the encrypted database with an empty one without a word. Test phones never go back to an older build.
