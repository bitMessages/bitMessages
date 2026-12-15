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
