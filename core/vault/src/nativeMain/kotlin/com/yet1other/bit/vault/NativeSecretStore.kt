package com.yet1other.bit.vault

import eu.anifantakis.lib.ksafe.KSafe

/**
 * The identity and the keys of the groups, KSafe's "secrets" on Apple targets (Keychain, after first unlock, this
 * device only; ADR-005). One per process, as every store here.
 */
fun nativeSecretStore(): ErasableSecretStore = store(SECRETS_FILE)

/**
 * The Saved messages that a wipe keeps, and nothing else (ADR-052). The wipe of the keys leaves it alone; to clear it
 * is to erase it.
 */
fun nativeSavedKeepStore(): ErasableSecretStore = store(SAVED_KEEP_FILE)

private fun store(file: String): ErasableSecretStore =
    DefaultErasableSecretStore(file, KSafe(fileName = file), KeychainKeys(file))
