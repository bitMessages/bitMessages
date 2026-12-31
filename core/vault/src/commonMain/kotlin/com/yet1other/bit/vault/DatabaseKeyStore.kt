package com.yet1other.bit.vault

/**
 * The key of the encrypted database, in a KSafe store of its own (ADR-006 §3): the wipe destroys the platform key that
 * encrypts it, and then nothing can read the database any more, also not a copy of its file.
 */
interface DatabaseKeyStore {
    suspend fun read(): DatabaseKeyState

    /**
     * The key for a new database: the one that is stored, else a new one, stored before this returns. **Only when there
     * is no `app.db`**: over a file that is there, a new key would lose it. A damaged entry is replaced, since nothing
     * is encrypted with it. Never [DatabaseKeyState.Absent].
     */
    suspend fun readOrMake(): DatabaseKeyState

    /**
     * Destroys the store and the platform keys behind it, the wipe's crypto-erase. Returns only when both are gone,
     * else it throws [KeyNotErased]; done again it goes on with what is left.
     */
    suspend fun erase()
}
