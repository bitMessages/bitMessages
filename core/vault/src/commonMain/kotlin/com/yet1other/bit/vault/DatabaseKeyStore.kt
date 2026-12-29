package com.yet1other.bit.vault

import com.yet1other.bit.common.Log
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.coroutines.CancellationException

/** What the store says about the key of the database (ADR-006 §4). Never printed with the key. */
sealed interface DatabaseKeyState {
    class Present(val key: ByteArray) : DatabaseKeyState {
        override fun toString(): String = "Present(***)"
    }

    /** The store was read and has no key. */
    data object Absent : DatabaseKeyState

    /** The phone was not unlocked since its start, or the store refuses for now. It says nothing about the key: ask again. */
    data object Unavailable : DatabaseKeyState

    /** There is an entry, and it is proven that it cannot be opened, or what was in it is no key. No later try helps. */
    data object Damaged : DatabaseKeyState
}

/**
 * The key of the encrypted database, in a KSafe store of its own (ADR-006 §3): the wipe destroys the platform key that encrypts it, and then nothing can
 * read the database any more, also not a copy of its file.
 */
class DatabaseKeyStore internal constructor(
    private val store: SecretStore,
    private val clear: suspend () -> Unit,
    private val platform: PlatformKeys,
    private val random: RandomBytes,
) {
    internal constructor(ksafe: KSafe, platform: PlatformKeys, random: RandomBytes) :
        this(KSafeSecretStore(ksafe), { ksafe.clearAll() }, platform, random)

    suspend fun read(): DatabaseKeyState = try {
        when (val stored = store.get(ENTRY)) {
            null -> DatabaseKeyState.Absent
            else -> parse(stored)?.let(DatabaseKeyState::Present) ?: DatabaseKeyState.Damaged
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: SecretDamagedException) {
        DatabaseKeyState.Damaged
    } catch (_: Exception) {
        // Also a fault without a name: taken for damage, it would offer to erase what a later try may read.
        DatabaseKeyState.Unavailable
    }

    /**
     * The key for a new database: the one that is stored, else a new one, stored before this returns. **Only when there is no `app.db`**: over a file
     * that is there, a new key would lose it. A damaged entry is replaced, since nothing is encrypted with it. Never [DatabaseKeyState.Absent].
     */
    suspend fun readOrMake(): DatabaseKeyState {
        val stored = read()
        if (stored is DatabaseKeyState.Present || stored == DatabaseKeyState.Unavailable) return stored
        val key = random.next(KEY_SIZE)
        return try {
            store.put(ENTRY, key.toHex())
            DatabaseKeyState.Present(key)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            DatabaseKeyState.Unavailable
        }
    }

    /**
     * Destroys the store and the platform keys behind it, the wipe's crypto-erase. Returns only when both are gone, else it throws [KeyNotErased]; done
     * again it goes on with what is left. KSafe itself only logs a platform key that it could not delete, so they are looked for here.
     *
     * The platform keys go also when the store could not be emptied (a full disk): without them nobody opens what is left in it. Nothing may be stored
     * after that before an erase went through, since KSafe still has the old key in memory; the wipe's marker sees to it.
     */
    suspend fun erase() {
        val notCleared = errorOf("clear") { clear() }
        val notDestroyed = errorOf("destroy") { platform.destroy() }
        val error = notDestroyed ?: notCleared ?: return
        throw KeyNotErased(platformKeyLeft = notDestroyed != null, error)
    }

    private inline fun errorOf(operation: String, call: () -> Unit): Exception? = try {
        call()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "$operation of the database key failed: ${e.keyStoreCode()}")
        e
    }

    private fun parse(stored: String): ByteArray? =
        runCatching { stored.hexToBytes() }.getOrNull()?.takeIf { it.size == KEY_SIZE }

    internal companion object {
        const val FILE = "database"
        const val ENTRY = "database.key.v1"
        const val KEY_SIZE = 32
        private const val TAG = "Vault"
    }
}

/** [platformKeyLeft]: what encrypts the key of the database is still in the Keystore or the Keychain, so the database can still be read. */
class KeyNotErased(val platformKeyLeft: Boolean, cause: Throwable) :
    Exception(if (platformKeyLeft) "the platform key of the database key is left" else "the store of the database key is not emptied", cause)

/** The keys that KSafe made in the Keystore or the Keychain for one store. */
internal fun interface PlatformKeys {
    /** Deletes them and looks again. Throws when one is left, or when that cannot be told. */
    fun destroy()
}

/** The start of the names of those keys, as KSafe 3.3.2 makes them (`KSafeAliasFormat`): a new version must be compared with it. */
internal fun platformKeyPrefix(file: String): String = "eu.anifantakis.ksafe.$file."
