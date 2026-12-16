# ADR-039: Emergency wipe before a runtime stop and a vault wipe exist (interim)

Status: Accepted 2026-12-15 as an interim (M9, PR 13). Not device-verified. M9 is not done while this ADR is in force.

## Context
M9 must stop the runtime and erase every secret before the database goes (§6.6). Neither `MeshRuntime.stop()` nor
`KeyVault.wipeAll()` exists, and iOS does not let an app end its own process.

## Decision
Until both APIs land, the wipe:
- fences the platform radio in generations (`RadioSwitch`: later commands and events are dropped, scan and advertising
  stop, open links are closed) and stops the Android foreground service;
- overwrites the identity entry of the secret store with an empty value, which the vault reads as Absent;
- unlinks the database files under the open connection.

After the wipe, Android starts a new process; iOS builds a new graph and root over the same secret store and drops the old
root. The marker and the resume at launch follow §6.6 and §7.5 unchanged.

## Consequences
- On iOS the old runtime stays in memory, fenced off the radio, until the process ends. It must not reach the new
  database or the shared secret store; a review checks this before the merge.
- The platform key behind the secret store (Android Keystore alias, iOS keychain item) survives, and so may an old
  copy of the encrypted entry on flash. That is not an erase in the M9 sense.
- Required before M9 is done: `KeyVault.wipeAll()` (every entry and the platform key) and `MeshRuntime.stop()`
  (core:messaging). Then the overwrite goes, and the fence stays as a safety net.

## Amendment (2026-12-15, the developer): not a secure erase before M11
While `app.db` is unencrypted, overwriting the identity entry and deleting files is not a secure erase: flash storage can
keep old blocks, and a forensic read may recover messages and keys. The wipe becomes a secure erase only as a
crypto-erase: the database is encrypted (M11, SQLCipher, ADR-006) and the wipe destroys the platform key that protects
the database key and the identity (Android Keystore alias, iOS keychain item). **M9 counts as done only with M11 and
that key destruction**, besides `KeyVault.wipeAll()` and `MeshRuntime.stop()`. Until then the app and its texts must not
call the wipe secure.

The iOS reset must not let the old graph reach the new database: if the old SQLDelight driver can open a new
connection on its own (a pool) at the same path, it would write old data into the new `app.db`. This check blocks the
merge of PR 13.

## Amendment (2026-12-15, the developer): Keychain items survive an uninstall on iOS
Deleting the app on iOS leaves its Keychain items, so the identity key survives a reinstall. `KeyVault.wipeAll()` therefore
comes with a purge at the first launch after an install: a fresh-install flag kept outside the Keychain (in the app's
container, which an uninstall removes). When the flag is missing, every Keychain item of the app is deleted before the
vault is read, and then the flag is written. Android needs no purge, because an uninstall removes its Keystore aliases. No
app text may promise that deleting the app erases everything. M9 also waits for this purge.

## Amendment (2026-12-15, the lead): session keys in memory after the iOS reset
On iOS, the old graph's `SessionManager` still holds its transport keys, and any keys kept for an unconfirmed message 3
(review 3.5, finding 12), until the process ends. The keys are never zeroed. Nothing can use them, because the radio
fence drops all traffic and the keys never reach a store, but they stay readable in the process memory.
`MeshRuntime.stop()` must therefore also zero and drop every session key. Until it does, this is a known gap of the
interim. Android ends its process, so the gap is iOS only.

## Amendment (2026-12-16, the lead): Saved messages that the user keeps
With "Also erase Saved messages" off, a copy of them outlives the wipe. It may not be what keeps the platform key alive, so it
moves to its own store and key; see [ADR-052](052-saved-messages.md). The key destruction above is unchanged.
