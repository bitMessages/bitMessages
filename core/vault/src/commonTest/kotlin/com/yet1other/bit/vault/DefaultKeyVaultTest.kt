package com.yet1other.bit.vault

import com.yet1other.bit.crypto.Fingerprint
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class DefaultKeyVaultTest {

    private class MemoryStore(var trouble: Exception? = null) : SecretStore {
        val values = HashMap<String, String>()

        override suspend fun get(key: String): String? {
            trouble?.let { throw it }
            return values[key]
        }

        override suspend fun put(key: String, value: String) {
            trouble?.let { throw it }
            values[key] = value
        }
    }

    @Test
    fun anEmptyStoreIsAbsentThenCreateMakesOneIdentity() = runTest {
        val store = MemoryStore()
        val vault = DefaultKeyVault(store)

        assertEquals(KeyVaultResult.Absent, vault.identity())
        val created = assertIs<KeyVaultResult.Present<IdentityKeys>>(vault.createIdentity()).value
        val read = assertIs<KeyVaultResult.Present<IdentityKeys>>(DefaultKeyVault(store).identity()).value

        assertContentEquals(created.noiseStatic.publicKey, read.noiseStatic.publicKey)
        assertContentEquals(created.signing.publicKey, read.signing.publicKey)
        assertContentEquals(Fingerprint.of(created.noiseStatic.publicKey, created.signing.publicKey), read.fingerprint)
        assertContentEquals(read.fingerprint.copyOf(8), read.peerId)
        assertIs<KeyVaultResult.Failed>(vault.createIdentity(), "never a second identity")
        assertEquals(1, store.values.size, "one entry holds both keys")
        assertTrue(store.values.values.single().length == 128)
    }

    @Test
    fun aLockedStoreIsUnavailableAndNothingIsCreated() = runTest {
        val store = MemoryStore(SecretsLockedException())
        val vault = DefaultKeyVault(store)

        assertEquals(KeyVaultResult.Unavailable, vault.identity())
        assertEquals(KeyVaultResult.Unavailable, vault.createIdentity())
        store.trouble = null
        assertEquals(KeyVaultResult.Absent, vault.identity())
    }

    @Test
    fun anotherErrorIsAFailureNotALockAndNothingIsCreated() = runTest {
        val store = MemoryStore(IllegalStateException("Keychain error -34018"))
        val vault = DefaultKeyVault(store)

        assertIs<KeyVaultResult.Failed>(vault.identity())
        assertIs<KeyVaultResult.Failed>(vault.createIdentity())
        assertTrue(store.values.isEmpty())
    }

    @Test
    fun aLockWhileTheKeysAreWrittenIsUnavailable() = runTest {
        val store =
            object : SecretStore {
                override suspend fun get(key: String): String? = null

                override suspend fun put(key: String, value: String) = throw SecretsLockedException()
            }

        assertEquals(KeyVaultResult.Unavailable, DefaultKeyVault(store).createIdentity())
    }

    @Test
    fun aDamagedEntryFailsAndIsNeverReplaced() = runTest {
        val store = MemoryStore().apply { values["identity.keys.v2"] = "abcd" }
        val vault = DefaultKeyVault(store)

        assertIs<KeyVaultResult.Failed>(vault.identity())
        assertIs<KeyVaultResult.Failed>(vault.createIdentity())
        assertEquals("abcd", store.values["identity.keys.v2"])
    }

    @Test
    fun keysAreNeverPrinted() {
        val keys = IdentityKeys(com.yet1other.bit.crypto.X25519.generate(), com.yet1other.bit.crypto.Ed25519.generate())
        assertEquals("IdentityKeys(***)", keys.toString())
    }
}
