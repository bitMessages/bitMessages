package com.yet1other.bit.testing

import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.vault.SecretStore

/** A fresh in-memory database with the schema (JDBC on the JVM, the native driver on iOS). */
expect fun inMemoryDatabaseDriverFactory(): DatabaseDriverFactory

/** A [SecretStore] in memory; survives a simulated restart when the same instance is reused. */
class MemorySecretStore : SecretStore {
    private val values = HashMap<String, String>()

    override suspend fun get(key: String): String? = values[key]

    override suspend fun put(key: String, value: String) {
        values[key] = value
    }
}
