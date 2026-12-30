package com.yet1other.bit.vault

import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DatabaseKeyStoreTest {

    private val steps = mutableListOf<String>()
    private var entry: String? = null
    private var readError: Exception? = null
    private var writeError: Exception? = null
    private var clearError: Exception? = null
    private var platformError: Exception? = null
    private var platformKey = true
    private var made = 0

    private val random = RandomBytes { size -> ByteArray(size) { made.toByte() }.also { made++ } }

    private val keys = DefaultDatabaseKeyStore(
        store = object : SecretStore {
            override suspend fun get(key: String): String? {
                readError?.let { throw it }
                return entry
            }

            override suspend fun put(key: String, value: String) {
                writeError?.let { throw it }
                steps += "stored"
                entry = value
            }
        },
        clear = {
            clearError?.let { throw it }
            steps += "cleared"
            entry = null
        },
        platform = object : PlatformKeys {
            override fun exists(): Boolean {
                platformError?.let { throw it }
                return platformKey
            }

            override fun destroy(): Boolean {
                platformError?.let { throw it }
                steps += "destroyed"
                return false // the clear took it
            }
        },
        random = random,
    )

    @Test
    fun aNewKeyIsStoredBeforeAnybodyHasItAndIsTheSameLater() = runTest {
        assertEquals(DatabaseKeyState.Absent, keys.read())

        val made = assertIs<DatabaseKeyState.Present>(keys.readOrMake())

        assertEquals(listOf("stored"), steps)
        assertEquals(32, made.key.size)
        assertContentEquals(made.key, assertIs<DatabaseKeyState.Present>(keys.read()).key)
        assertContentEquals(made.key, assertIs<DatabaseKeyState.Present>(keys.readOrMake()).key, "not a second one")
    }

    @Test
    fun aKeyThatCouldNotBeStoredIsGivenToNobody() = runTest {
        writeError = SecretsLockedException()
        assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake())
        writeError = IllegalStateException("no space left")
        assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake())
        assertEquals(DatabaseKeyState.Absent, keys.read())
    }

    /** KSafe has its platform key in memory after somebody deleted it. The new database could not be opened after the next start. */
    @Test
    fun noDatabaseIsMadeWithAKeyWhosePlatformKeyIsGone() = runTest {
        platformKey = false
        assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake())
        assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake(), "also not with the one stored a moment ago")
        platformKey = true
        platformError = IllegalStateException("Keychain error -25291")
        assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake(), "nobody knows")
        platformError = null
        assertIs<DatabaseKeyState.Present>(keys.readOrMake())
        assertEquals(1, made)
    }

    /** Damage offers to erase everything, so nothing that may pass is called that. */
    @Test
    fun onlyProvenDamageIsDamage() = runTest {
        entry = ByteArray(32).toHex()
        for (passing in listOf(SecretsLockedException(), IllegalStateException("KSafe: Keychain error -34018"), Exception("disk I/O error"))) {
            readError = passing
            assertEquals(DatabaseKeyState.Unavailable, keys.read(), "$passing")
            assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake(), "$passing")
        }
        assertEquals(0, made, "no key is made over one that may still be there")

        readError = SecretDamagedException()
        assertEquals(DatabaseKeyState.Damaged, keys.read())
        readError = null
        for (noKey in listOf("00", "xx".repeat(32), ByteArray(33).toHex())) {
            entry = noKey
            assertEquals(DatabaseKeyState.Damaged, keys.read(), noKey)
        }
    }

    /** Asked for only when there is no database: nothing is encrypted with what was damaged. */
    @Test
    fun aNewDatabaseGetsAKeyInPlaceOfADamagedOne() = runTest {
        entry = "damaged"

        val made = assertIs<DatabaseKeyState.Present>(keys.readOrMake())

        assertContentEquals(made.key, assertIs<DatabaseKeyState.Present>(keys.read()).key)
    }

    @Test
    fun afterAnEraseTheKeyIsGoneAndTheNextOneIsNew() = runTest {
        val old = assertIs<DatabaseKeyState.Present>(keys.readOrMake()).key

        keys.erase()

        assertEquals(DatabaseKeyState.Absent, keys.read())
        assertEquals(listOf("stored", "cleared", "destroyed"), steps)
        assertFalse(old.contentEquals(assertIs<DatabaseKeyState.Present>(keys.readOrMake()).key))
    }

    @Test
    fun anEraseSaysThatThePlatformKeyIsLeftAndCanBeDoneAgain() = runTest {
        keys.readOrMake()
        platformError = IllegalStateException("a key is left in the Keystore")
        assertTrue(assertFailsWith<KeyNotErased> { keys.erase() }.platformKeyLeft)

        platformError = null
        keys.erase()
        assertEquals(DatabaseKeyState.Absent, keys.read())
    }

    /** On a full disk the store cannot be emptied. The platform key goes all the same, and with it what the store says. */
    @Test
    fun aStoreThatCannotBeEmptiedLosesItsPlatformKeyAndTheEraseFails() = runTest {
        keys.readOrMake()
        clearError = Exception("no space left")

        assertFalse(assertFailsWith<KeyNotErased> { keys.erase() }.platformKeyLeft)

        assertEquals("destroyed", steps.last())
    }

    /** The wipe is killed after the first erase: the database cannot be read, and the identity goes when the wipe is done again. */
    @Test
    fun theDatabaseKeyGoesBeforeTheIdentityAndARefusalOfOneDoesNotKeepTheOther() = runTest {
        val identity = mutableMapOf(DefaultKeyVault.IDENTITY_KEY to "keys")
        var refuses = true
        val secrets = object : ErasableSecretStore {
            override suspend fun get(key: String) = identity[key]
            override suspend fun put(key: String, value: String) = error("a wipe writes nothing")
            override suspend fun erase() {
                if (refuses) throw SecretsLockedException()
                steps += "identity"
                identity.clear()
            }
        }
        keys.readOrMake()

        assertFailsWith<SecretsLockedException> { eraseKeys(keys, secrets) }
        assertEquals(DatabaseKeyState.Absent, keys.read())
        assertEquals("keys", identity[DefaultKeyVault.IDENTITY_KEY])

        refuses = false
        platformError = IllegalStateException("a key is left in the Keystore")
        steps.clear()
        assertFailsWith<KeyNotErased> { eraseKeys(keys, secrets) }
        assertEquals(null, identity[DefaultKeyVault.IDENTITY_KEY])

        platformError = null
        steps.clear()
        eraseKeys(keys, secrets)
        assertEquals(listOf("cleared", "destroyed", "identity"), steps.take(3))
    }

    @Test
    fun theKeyIsNotPrinted() = runTest {
        assertEquals("Present(***)", keys.readOrMake().toString())
    }
}
