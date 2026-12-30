package com.yet1other.bit.vault

import com.yet1other.bit.common.Log
import eu.anifantakis.lib.ksafe.KSafe
import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Nothing secret is stored before the platform key is seen to be there. After an erase that could not empty the file,
 * KSafe still has the old key in memory; what it encrypts with that nobody could open after the next start, and an
 * identity that is there and closed is never made anew (ADR-005). So where there is no key a word that is no secret
 * goes first, which makes KSafe make one.
 */
internal class DefaultErasableSecretStore(
    private val file: String,
    private val store: SecretStore,
    private val clear: suspend () -> Unit,
    private val platform: PlatformKeys,
) : ErasableSecretStore {
    constructor(
        file: String,
        ksafe: KSafe,
        platform: PlatformKeys,
    ) : this(file, KSafeSecretStore(ksafe), { ksafe.clearAll() }, platform)

    /** No write between the two halves of an erase: its key would be deleted behind KSafe's back. */
    private val lock = Mutex()

    @Volatile private var keySeen = false

    override suspend fun get(key: String): String? = store.get(key)

    override suspend fun put(key: String, value: String) = lock.withLock {
        if (!keySeen) {
            if (!keyIsThere()) {
                store.put(FIRST, "1")
                if (!keyIsThere()) {
                    Log.w(TAG, "the platform key of $file is gone")
                    throw SecretsLockedException()
                }
            }
            keySeen = true
        }
        store.put(key, value)
    }

    override suspend fun delete(key: String) = lock.withLock { store.delete(key) }

    override suspend fun erase() = lock.withLock {
        keySeen = false
        eraseStore(file, clear, platform)
    }

    private fun keyIsThere(): Boolean =
        try {
            platform.exists()
        } catch (e: Exception) {
            throw if (e.isLocked()) SecretsLockedException(e) else e
        }

    internal companion object {
        const val FIRST = "first"
        private const val TAG = "Vault"
    }
}
