package com.yet1other.bit.vault

/**
 * A KSafe store. Values are strings. [get] is null only when there is no such entry or it is empty. An entry that
 * cannot be read throws: [SecretsLockedException] when an unlock or a later try may help, [SecretDamagedException] when
 * none will, anything else when it is a fault of the store.
 */
interface SecretStore {
    suspend fun get(key: String): String?

    suspend fun put(key: String, value: String)

    /** Done when the store has it. No such entry: nothing to do. */
    suspend fun delete(key: String) = put(key, "")
}
