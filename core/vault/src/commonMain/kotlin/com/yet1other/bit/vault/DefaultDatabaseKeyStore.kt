package com.yet1other.bit.vault

import com.yet1other.bit.common.Log
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.coroutines.CancellationException

internal class DefaultDatabaseKeyStore(
    private val store: SecretStore,
    private val clear: suspend () -> Unit,
    private val platform: PlatformKeys,
    private val random: RandomBytes,
) : DatabaseKeyStore {
    constructor(
        ksafe: KSafe,
        platform: PlatformKeys,
        random: RandomBytes,
    ) : this(KSafeSecretStore(ksafe), { ksafe.clearAll() }, platform, random)

    override suspend fun read(): DatabaseKeyState =
        try {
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

    override suspend fun readOrMake(): DatabaseKeyState {
        val stored = read()
        if (stored == DatabaseKeyState.Unavailable) return stored
        return try {
            val present =
                stored as? DatabaseKeyState.Present
                    ?: DatabaseKeyState.Present(random.next(KEY_SIZE)).also { store.put(ENTRY, it.key.toHex()) }
            // After an erase in this process KSafe may still have a platform key in memory that is gone. What it
            // encrypts with that nobody reads after
            // the next start, so no database is made with it; that start finds a damaged entry and makes a new key.
            if (platform.exists()) present
            else DatabaseKeyState.Unavailable.also { Log.w(TAG, "the platform key of the database key is gone") }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            DatabaseKeyState.Unavailable
        }
    }

    override suspend fun erase() = eraseStore(FILE, clear, platform)

    private fun parse(stored: String): ByteArray? = runCatching {
        stored.hexToBytes()
    }
        .getOrNull()
        ?.takeIf { it.size == KEY_SIZE }

    companion object {
        const val FILE = "database"
        const val ENTRY = "database.key.v1"
        const val KEY_SIZE = 32
        private const val TAG = "Vault"
    }
}
