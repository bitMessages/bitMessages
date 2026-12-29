package com.yet1other.bit.vault

import android.content.Context
import com.yet1other.bit.common.state.RandomBytes
import eu.anifantakis.lib.ksafe.KSafe
import java.security.KeyStore

/** One per process, as [androidSecretStore]. */
fun androidDatabaseKeyStore(context: Context, random: RandomBytes): DatabaseKeyStore = DefaultDatabaseKeyStore(
    KSafe(context.applicationContext, fileName = DefaultDatabaseKeyStore.FILE),
    PlatformKeys { destroyKeystoreKeys(platformKeyPrefix(DefaultDatabaseKeyStore.FILE)) },
    random,
)

private fun destroyKeystoreKeys(prefix: String) {
    val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    fun names() = keystore.aliases().toList().filter { it.startsWith(prefix) }
    names().forEach(keystore::deleteEntry)
    check(names().isEmpty()) { "a key is left in the Keystore" }
}
