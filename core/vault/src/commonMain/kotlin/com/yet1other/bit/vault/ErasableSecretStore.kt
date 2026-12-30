package com.yet1other.bit.vault

import com.yet1other.bit.common.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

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
