package com.yet1other.bit.vault

import android.content.Context
import com.yet1other.bit.common.state.RandomBytes
import eu.anifantakis.lib.ksafe.KSafe
import java.security.KeyStore

/** One per process, as [androidSecretStore]. */
fun androidDatabaseKeyStore(context: Context, random: RandomBytes): DatabaseKeyStore =
    DefaultDatabaseKeyStore(
        KSafe(context.applicationContext, fileName = DefaultDatabaseKeyStore.FILE),
        KeystoreKeys(DefaultDatabaseKeyStore.FILE),
        random,
    )

internal class KeystoreKeys(private val file: String) : PlatformKeys {
    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    override fun exists(): Boolean = keystore().containsAlias(platformKeyName(file))

    override fun destroy(): Boolean {
        val keystore = keystore()
        fun names() = keystore.aliases().toList().filter { it.startsWith(platformKeyPrefix(file)) }
        val found = names()
        found.forEach(keystore::deleteEntry)
        check(names().isEmpty()) { "a key is left in the Keystore" }
        return found.isNotEmpty()
    }
}
