# M11, database encryption: facts and a proposal

Status: **draft** · 2026-12-29 · branch `core/sqlcipher-study`, schema 20 · changes ADR-006 if accepted. No production code changed.
Runs: this Mac, the iPhone Duo simulator, emulator-5554 (Android 16, 16 KB pages). **No phone.** Another agent's builds ran on the Mac meanwhile (load 3 to 6), so read the times as sizes, not as exact values. A phone is slower.

## In short
- `io.github.yet300:sqlcipher-driver` 0.1.0 is fit as the **carrier of the SQLCipher binary**. Its **driver factories are not fit** for this app. Proposal: its binaries, our own two factories in `core:database`. No other library.
- With a raw key the database opens in about 1 ms. The library's passphrase way costs 175 ms (simulator) and 360 ms (emulator) at each open.
- The migration of ADR-006 has two faults, one of which destroys the database. A shorter one below survived 60 kills.
- **On Android a build without encryption deletes an encrypted database without a word** (section 4). Tried on the emulator.
- Only test phones have a plaintext database. I recommend **no migration**: the "cannot be opened" screen, which we need anyway, covers them. **Ruslan decides.**

## 1. The library
| Question | Fact | From |
|---|---|---|
| Version | only 0.1.0 (2026-07-08) | Maven Central |
| Licence | Apache-2.0. SQLCipher: BSD-style (Zetetic), its text must be shown in the app. SQLite: public domain | POM, NOTICE |
| SQLCipher / SQLite | 4.16.0 community / 3.53.1 on both platforms. Zetetic's newest is 4.22.0 / 3.55.0 (December 2026) | binaries, changelog |
| Targets | Android (minSdk 26, ours is 29), iosArm64, iosSimulatorArm64, macOS. **No JVM** | catalog, Maven |
| Kotlin, SQLDelight | built with 2.4.0 and 2.3.2; compiles, links and runs with our 2.5.0 and 2.4.1. `generateAsync` through `Schema.synchronous()`, as today | our build |
| Crypto | iOS: CommonCrypto. Android: LibTomCrypt inside Zetetic's `.so`. HMAC-SHA512 for each page | `cipher_provider`, `cipher_settings` |
| Size | Android arm64: 2.08 MB, 1.02 MB with gzip. iOS: about 1.3 MB of code and constants | files, sections |
| 16 KB pages | all LOAD segments of the arm64 `.so` are aligned to 0x4000; it ran on the emulator with 16 KB pages | `readelf`, run |

**What the iOS binary is.** The object in the published klib has the same code, constants and data as the one in the library's repository (SHA-256 of these sections). I built SQLCipher 4.16.0 from
Zetetic's tag with the flags of the library's script: the same 315 exported symbols, and the same strings and data. The machine code differs (1 223 636 and 1 224 796 B): the published one was
built with SDK 26.4, mine with 27.2. So everything fits what it says, but it is **not reproduced bit for bit**. The script checks no hash of the source it downloads. The next release should be built in CI, with
that hash and the compiler version written down.

**Host tests** stay on plain JDBC SQLite: they check SQL and logic, never encryption.

### Why its factories do not fit
| We need | 0.1.0 | Shown by |
|---|---|---|
| Foreign keys on | off, with no way in | simulator: `foreign_keys` is 0. Our `ON DELETE` rules would do nothing |
| The iOS folder that is kept out of backups | SQLiter's default, no choice | source |
| A raw key | a passphrase on both platforms: PBKDF2 with 256 000 rounds for **each connection** | source, section 7 |
| WAL on Android | off: journal mode DELETE | source of Zetetic |
| The opened Android database, for `AndroidTransactions` | hidden | source |
| Read-only and no migration (version check, Saved messages before a wipe) | none | source |
| No SQL in an error | SQLiter prints `error while compiling: <sql>` and puts it into the exception. For `PRAGMA key` that is the key | source; not provoked |

### Two ways
| | A. Our factories (recommended) | B. Library 0.2 |
|---|---|---|
| Work | small; both tries pass (simulator, emulator) | config for foreign keys, folder, WAL and raw key; a silent logger; a callback with the opened Android database; `openReadOnly`; then a release and an update here |
| For | one place, our tests, no wait for a release; `DatabaseDriverFactory` stays as it is | other apps gain |
| Against | `net.zetetic:sqlcipher-android` becomes a direct dependency (it already comes with the library) | the API follows one app; each fault needs a release |

A does not exclude B later. With either, the library needs a release with a **newer SQLCipher**.

### From 4.16.0 to 4.22.0
The changelog names no change of the file format. In the library: one number in the script, one in its catalog, new archives. Both platforms should run one version. What matters for us:
- 4.21: a race between the first connections of a process. The fix needs a new flag, `SQLITE_EXTRA_INIT_MUTEXED`, in the script. Our iOS driver has two connections.
- 4.21: `SQLITE_CORRUPT` after a rolled back schema change, with an intact file. We run migrations.
- 4.17: clearer errors for a wrong key. 4.19: escaping in `sqlcipher_export()`.
- SQLite 3.53.2 to 3.55.0: several CVEs. The ones I read need hostile SQL, a crafted database file, or the FTS, R-Tree or session extension. We use none of these extensions and open no file of others. I found nothing urgent, but **ship 4.22.0 or newer**.

## 2. Links on iOS
| Link | Result |
|---|---|
| Neither the library nor `-lsqlite3` | the link fails, loudly |
| The library only (test binary, whole app) | links, no `libsqlite3` in the app, no undefined `sqlite3_*`. **Nothing of ours needs the system SQLite.** KSafe is over DataStore |
| Both (test binary, whole app) | SQLCipher won, with the system library still loaded |
| Both, a small C program | archive first: encrypted. **`-lsqlite3` first: `PRAGMA key` does nothing and the file begins with `SQLite format 3`** |

The trap of ADR-006 is real, and the order decides. The flag comes from **four** places: the convention plugin, `core/testing/build.gradle.kts`, `Config.xcconfig`, and SQLDelight's own `linkSqlite`, which is on by default. All must go.

On the simulator: `cipher_version` 4.16.0, `cipher_status` 1; no marker text in the file or in the WAL; a wrong key and no key both fail and change nothing. The same on the emulator.
The check at each open: an empty `PRAGMA cipher_version` means a wrong link, and the app refuses to open.

## 3. Our SQL
- Migrations 1 to 19 over an encrypted `1.db` give the same `sqlite_schema`, byte for byte, as the system SQLite of the Mac. `integrity_check` and `foreign_key_check` are clean. The existing 27 native tests of `core:database` pass over the new binary.
- We use partial indexes, composite keys, triggers, `WITHOUT ROWID` and one recursive query; no FTS, no JSON, no `RETURNING`. All there. WAL and `secure_delete` (on) too.
- **Better:** one SQLite 3.53 or newer instead of 3.22 on Android 10. (Our minSdk is 29, so Android 8 and 9 do not count.) UPSERT becomes usable, and an `IN` list may have 32 766 values, not 999.
- **Worse:** the fixes of SQLite are ours to ship, not the system's.
- **Android, `synchronous`:** Zetetic sets NORMAL in WAL. A kill loses nothing, but a power cut can lose the last commits, and ADR-009 wants a change on disk before the radio. iOS has FULL. What our Android has today I did not read. To be set to FULL and measured in the task.

## 4. The key
**32 bytes from `RandomBytes`, raw, without a salt: `x'<64 hex>'`.** SQLCipher then makes a random salt and stores it as the first 16 bytes of the file. The form with 96 hex digits sets the salt ourselves. It is needed only with
`cipher_plaintext_header_size`, which leaves the first 32 bytes readable: the file then **does** begin with `SQLite format 3`, and the header check says nothing. We have no use for that. So the header check stays simple: the first 16 bytes are not `SQLite format 3`.

**A KSafe store of its own, `database`.** All entries of `secrets` share one platform key, so an erased entry leaves the key that could open an old copy on flash. `clearAll()` on a store of its own deletes the platform key too: the crypto-erase
of ADR-039. KSafe only logs when that deletion fails, so the wipe must check it. Readable after the first unlock, this device only, as today.

| At launch, after an unfinished wipe | Then |
|---|---|
| No `app.db` | read the key or make one, **store it first**, then create the database. A key entry that cannot be opened may be replaced here: it opens nothing |
| Encrypted `app.db`, key there | open, check `cipher_version`, then the version check |
| Encrypted, the store is locked or refuses for now | try again; no new key, no new file |
| Encrypted, **no key, or it does not open the file** | the new screen. Never a new key |
| Plaintext `app.db` | the migration, or the same screen (section 6) |

- **iOS, background start before the first unlock:** `UnlockGate` already holds everything back. On a phone that is locked later, the file and the key are both readable.
- **Android, start after a boot:** `BOOT_COMPLETED` comes after the first unlock, and nothing of ours is direct boot aware. But KSafe also says "locked" for a passing Keystore fault: a few tries, then the screen with "Try again".
- **Restored phone:** `app.db` is excluded from backups and transfers on both platforms, and the platform key does not move. So there is no database, and the app starts fresh.
- **The screen:** "Your messages can't be opened on this phone", with "Try again" and "Erase and start over", which is the emergency wipe with its hold. Text and design are open.
- **Order at launch:** today's version check reads the file without a key. Over an encrypted file it says "unreadable", and that means "may open", so the "Update" screen would never come. The key must be read first, in `launchApp`, before the graph. How long a Keystore read takes there is not measured.
- **An older build on Android deletes the encrypted file.** Tried with the system SQLite over it: the file was replaced by an empty database, with no error, and the right key opened nothing afterwards. Every build from before M11 does that when it is installed over a newer one. Zetetic's
  own handler keeps the file. For the test phones: never go back to an older build. To protect other branches, `Unreadable` could become a stop before M11: a small task of its own.
- `SQLITE_NOTADB` counts as a refusal that passes, so jobs would try a wrong key for ever. The check before the graph prevents that.

## 5. The wipe
Order: marker; stop, and copy Saved messages; **the store `database`, then the identity and the group keys**; `app.db`, its side files, `app.enc.db*`; the rest as now. The files of the chats have their keys in the database, so they become unreadable with it.

- **A fault to prevent.** After a kill, step 1 runs again while `app.db` exists: it clears the kept copy and reads the notes anew. With the key gone it would clear, and then read nothing: **the notes that the user chose to keep are lost**.
  New rule: `app.db` is there and its key is *absent* → step 1 had finished, leave the copy. Locked or damaged is not absent.
- `savedToKeep` opens with the key, read-only. The kept copy still lives in `secrets`; ADR-052 already wants a store of its own.
- The database after a wipe gets a **new** key. The notes are written into it as rows, as today.
- A wipe in the middle of a migration: at launch the wipe is finished first, so the migration never goes on. The wipe must delete `app.enc.db` and its `-journal`, and `app.plain.bak*` if the old plan stays. Until the last rename the plaintext is there and is only deleted, as today.

## 6. The migration
**Faults of the plan in ADR-006**
1. **A WAL of the plaintext file beside the encrypted one destroys it.** Tried: the `-wal` of a killed app, and the encrypted file put in the place of `app.db`. It is "malformed" at the first open, and still so after the `-wal` is removed.
2. **Two renames.** Killed between them, there is no `app.db`: it looks like a first launch, or like a wipe past its database step.

Marker and backup are not needed: the header of `app.db` tells its state.

**Shorter plan:** (1) delete `app.enc.db*`; (2) open plain, `journal_mode=DELETE`, and go on only when `-wal` is gone; (3) `ATTACH`, `sqlcipher_export`, `enc.user_version`, `DETACH`; (4) open with the key: `cipher_version`, `integrity_check`, equal
row counts; (5) sync the file, **one** rename over `app.db`, sync the folder. Killed before the rename: still plain, it starts again. After it: done.

| Case | Result (Mac, SQLCipher 4.16.0) |
|---|---|
| 60 kills at random times, 100 000 messages, a WAL left behind each time | 50 before the rename, 10 after. Each time the next run ended with all rows and a clean `integrity_check` |
| Disk full in the export | fails, the plaintext is intact. It needs free room of the size of the file |
| 214 MB | 2.2 s in all, 11 MB of memory |
| Rowids, order of rows, counters of `AUTOINCREMENT` | kept |
| Power loss | not tried; hence the syncs in 5 |

| Export + check | Simulator | Emulator |
|---|---|---|
| 10 000 messages, 2 MB | 0.06 + 0.01 s | 0.2 + 0.03 s |
| 100 000 messages, 20 MB | 0.08 + 0.25 s | 0.3 + 1.6 s |
| 100 000 messages and voice notes, 213 MB | not run | 2.3 + 3.6 s |

**The name.** The ADR says `app.plain.bak`, not `app.db.bak`: honest, since it is plaintext. But it keeps the whole history readable until the next good open. The shorter plan has no such file. Either way old blocks can stay on flash until they are reused; only the phone's own file encryption covers those.

**Is it worth its code?** It is code and kill tests for a handful of test phones, and a messenger that knows how to open a plaintext database. Without it those phones show the new screen, and "Erase and start over" gives a new identity: chats, groups and verified contacts are gone.
I recommend that. If Ruslan wants to keep the data, the shorter plan can be built, and should be removed before the beta.

## 7. Cost
Medians in ms, our schema, 50 chats, 100 000 messages, plain → encrypted. "Message" is one transaction: an insert and an update of the chat.

| | Simulator | Emulator |
|---|---|---|
| Open the database | 0.94 → 1.07 | 0.39 → 0.93 |
| Chat list | 0.14 → 0.15 | 0.03 → 0.10 |
| Open a chat (60 messages) | 0.09 → 0.13 | 0.05 → 0.27 |
| One incoming message | 0.13 → 0.17 | 1.87 → 0.54 (not the same journal settings, see section 3) |
| Open with a passphrase, as the library does | 175 | 364 |

These queries are shortened. With the real SQL, on the Mac: chat list 0.74 → 1.53, open a chat 1.86 → 2.19, and reading every text for a search 17 → 45. So nobody will see the difference, except perhaps in a search over a very long history.

## Change to ADR-006
1. SQLCipher through the binaries of `io.github.yet300:sqlcipher-driver`, 4.22.0 or newer on both platforms; the factories are ours.
2. A raw key of 32 bytes, no salt, no plaintext header, in a KSafe store of its own; the launch table of section 4; `cipher_version` checked at each open.
3. The wipe destroys that store first, with the rule for the kept notes of section 5.
4. No migration, or the shorter plan.
5. `-lsqlite3` goes from all four places, and the build checks that the app does not link `libsqlite3`.

## Tasks in order
| # | Task | Owner |
|---|---|---|
| 1 | A release of the library: SQLCipher 4.22.0, `SQLITE_EXTRA_INIT_MUTEXED`, a hash of the source, built in CI | Ruslan |
| 2 | ADR-006; the catalog: `sqlcipher-driver`, and `net.zetetic:sqlcipher-android` in the same version; `SqlDelightConventionPlugin`: `linkSqlite.set(false)`, no `-lsqlite3`; the same line out of `core/testing` | lead |
| 3 | `core:vault`: the store of the key (absent, locked, damaged, present) and its checked erase. `core:database`: both factories, read-only opens with the key, the header check, `synchronous` on Android. Negative tests: wrong key, no key, wrong link, plaintext file, missing key over a file | core |
| 4 | `shared/logic`: the key before the graph, the launch table; `Config.xcconfig` without `-lsqlite3`; the order and the rule of the wipe; the screen; the licences page | app |
| 5 | Only if wanted: the migration with a kill test | core |
| 6 | `check-minified.sh` also opens an encrypted database; a CI check of the header and of what the app links | lead, core |
| 7 | The big device test: Pixel, iPhone, one Android 10 or 11: start after a reboot, wipe, times | validation |

2 to 4 are merged together. **Tests on Android:** the try used `androidx.test:runner` and `androidx.test.ext:junit`, which are not agreed. M11 does without them: `check-minified.sh` already runs our crypto on an emulator, and it can open,
reopen and refuse a database there, on the build that R8 leaves.

## Questions for Ruslan
1. **The test phones: start anew, or migrate?** Recommendation: start anew. Their chats, groups and identity are lost.
2. **A library release with SQLCipher 4.22.0 for M11?** Recommendation: yes. The work can start on 0.1.0.
3. **Our factories, or an extended library?** Recommendation: ours.
4. **When the key cannot be opened: only "Try again" and "Erase and start over"?** Recommendation: yes. The messages cannot be recovered, and the screen should say so.
