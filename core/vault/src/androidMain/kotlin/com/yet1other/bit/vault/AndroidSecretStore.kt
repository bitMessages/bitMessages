package com.yet1other.bit.vault

import android.content.Context
import eu.anifantakis.lib.ksafe.KSafe

/**
 * The identity and the keys of the groups, KSafe's "secrets" on Android (Keystore, ADR-005). One per process, as every
 * store here.
 */
fun androidSecretStore(context: Context): ErasableSecretStore = store(context, SECRETS_FILE)

/**
 * The Saved messages that a wipe keeps, and nothing else (ADR-052). The wipe of the keys leaves it alone; to clear it
 * is to erase it.
 */
fun androidSavedKeepStore(context: Context): ErasableSecretStore = store(context, SAVED_KEEP_FILE)

private fun store(context: Context, file: String): ErasableSecretStore =
    DefaultErasableSecretStore(file, KSafe(context.applicationContext, fileName = file), KeystoreKeys(file))
