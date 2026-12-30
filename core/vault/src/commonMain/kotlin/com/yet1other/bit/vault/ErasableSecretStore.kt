package com.yet1other.bit.vault

import com.yet1other.bit.common.Log
import eu.anifantakis.lib.ksafe.KSafe
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A [SecretStore] of its own file and its own platform key, which can go as a whole: the crypto-erase of a wipe
 * (ADR-039).
 */
interface ErasableSecretStore : SecretStore {
    /**
     * Destroys every entry and the platform keys behind them, so that also an old copy of the file cannot be read.
     * Returns only when both are gone, else it throws [KeyNotErased]; done again it goes on with what is left. The
     * store can be used again after it, under a new key.
     */
    suspend fun erase()
}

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

/**
 * KSafe itself only logs a platform key that it could not delete, so they are looked for here. They go also when the
 * file could not be emptied (a full disk): without them nobody opens what is left in it. Nothing may be stored after
 * that before an erase went through, since KSafe still has the old key in memory; the wipe's marker sees to it.
 *
 * KSafe makes its two keys by itself soon after a store is opened, so for a wipe that goes on at the start of the app
 * they can come in the middle of this. A key found after the clear is such a one, or one that KSafe could not delete.
 * It goes, and the clear is done again: only that takes it out of KSafe's memory too.
 */
internal suspend fun eraseStore(file: String, clear: suspend () -> Unit, platform: PlatformKeys) {
    var tries = 0
    while (true) {
        val notCleared = errorOf("clear", file) { clear() }
        var found = false
        val notDestroyed = errorOf("destroy", file) { found = platform.destroy() }
        if (notCleared == null && notDestroyed == null && !found) return
        if (++tries < MAX_TRIES) {
            delay(TRY_AGAIN_MS)
            continue
        }
        // The last key that was found is deleted then, and what KSafe may still have in memory the first put finds out.
        val error = notDestroyed ?: notCleared ?: return
        throw KeyNotErased(platformKeyLeft = notDestroyed != null, error)
    }
}

/** KSafe makes them once for each store that is opened, in some tens of ms. */
private const val MAX_TRIES = 5
private const val TRY_AGAIN_MS = 100L

private inline fun errorOf(operation: String, file: String, call: () -> Unit): Exception? =
    try {
        call()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Vault", "$operation of $file failed: ${e.keyStoreCode()}")
        e
    }

/**
 * [platformKeyLeft]: what encrypts the store is still in the Keystore or the Keychain, so what it protects can still be
 * read.
 */
class KeyNotErased(val platformKeyLeft: Boolean, cause: Throwable) :
    Exception(if (platformKeyLeft) "the platform key of a store is left" else "a store is not emptied", cause)

/** The keys that KSafe made in the Keystore or the Keychain for one store. */
internal interface PlatformKeys {
    /** Whether the one is there that KSafe encrypts the entries of the store with. Throws when that cannot be told. */
    fun exists(): Boolean

    /** Deletes them and looks again; whether there was one. Throws when one is left, or when that cannot be told. */
    fun destroy(): Boolean
}

/**
 * The start of the names of those keys, as KSafe 3.3.2 makes them (`KSafeAliasFormat`): a new version must be compared
 * with it.
 */
internal fun platformKeyPrefix(file: String): String = "eu.anifantakis.ksafe.$file."

/**
 * The whole name of the one that encrypts the entries (`KSafeReservedKeys.MASTER`). The store never changes its keys,
 * so it has no generation in it.
 */
internal fun platformKeyName(file: String): String = platformKeyPrefix(file) + "__ksafe_master__"

/** The files of KSafe, which takes only a-z, 0-9 and _ in a name. */
internal const val SECRETS_FILE = "secrets"

/** ADR-052: only the copy of Saved messages that a wipe keeps. */
internal const val SAVED_KEEP_FILE = "saved_keep"
