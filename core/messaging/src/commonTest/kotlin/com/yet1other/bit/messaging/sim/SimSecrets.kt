package com.yet1other.bit.messaging.sim

import com.yet1other.bit.vault.SecretStore

/**
 * A key store that can stop at a write, as a process does that dies, and go back to an older state, as a restored phone
 * does.
 */
internal class SimSecrets : SecretStore {
    private var values = emptyMap<String, String>()

    /** Before each write. */
    var onWrite: suspend () -> Unit = {}

    /** Entries that are here and do not open, until they are written anew. */
    val damaged = HashSet<String>()

    override suspend fun get(key: String): String? {
        check(key !in damaged) { "the entry cannot be opened" }
        return values[key]
    }

    override suspend fun put(key: String, value: String) {
        onWrite()
        values = values + (key to value)
        damaged -= key
    }

    fun copy(): Map<String, String> = values

    fun restore(copy: Map<String, String>) {
        values = copy
    }
}
