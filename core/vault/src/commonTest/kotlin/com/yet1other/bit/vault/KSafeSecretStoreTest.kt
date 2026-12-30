package com.yet1other.bit.vault

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** The messages are those of KSafe 3.3.2: a new version must be compared with them. */
class KSafeSecretStoreTest {

    private object NoPlatformKeys : PlatformKeys {
        override fun exists() = error("not asked")

        override fun destroy() = error("not asked")
    }

    private val locked =
        listOf(
            "KSafe: Cannot access Keystore key - device is locked.",
            "KSafe: Cannot access Keychain - device is locked. Try again.",
            "KSafe: Keychain error -25291 for account com.app.secrets.key",
            "KSafe: Failed to unwrap AES key with Secure Enclave: x [osstatus=-25308] [transient Keychain failure]",
        )
    private val faults =
        listOf(
            "KSafe: Keychain error -34018 for account com.app.secrets.key",
            "KSafe: Failed to store key in Keychain, status: -34018",
            "KSafe: AES-GCM authentication failed",
            "disk I/O error",
        )

    private fun failing(message: String) =
        IllegalStateException(message).let { error ->
            KSafeSecretStore(read = { _, _ -> throw error }, has = { true }, write = { _, _ -> throw error })
        }

    @Test
    fun aLockAndAFaultAreToldApart() = runTest {
        for (message in locked) {
            assertFailsWith<SecretsLockedException>(message) { failing(message).get("a") }
            assertFailsWith<SecretsLockedException>(message) { failing(message).put("a", "b") }
        }
        for (message in faults) {
            assertFailsWith<IllegalStateException>(message) { failing(message).get("a") }
            assertFailsWith<IllegalStateException>(message) { failing(message).put("a", "b") }
        }
    }

    /** KSafe answers with the default then, as if there were none. */
    @Test
    fun anEntryThatCannotBeOpenedIsNotAbsentAndNoKeysAreMadeOverIt() = runTest {
        var writes = 0
        val store = KSafeSecretStore(read = { _, default -> default }, has = { true }, write = { _, _ -> writes++ })

        assertFailsWith<SecretDamagedException> { store.get("a") }
        assertEquals(2_000, testScheduler.currentTime, "not at the first answer")
        assertIs<KeyVaultResult.Failed>(DefaultKeyVault(store).createIdentity())
        assertEquals(0, writes)
    }

    /**
     * The [answers] of KSafe one after the other, null for the default; the entry is there for the first [hasFor]
     * questions.
     */
    private fun answering(vararg answers: String?, hasFor: Int = Int.MAX_VALUE): KSafeSecretStore {
        val left = answers.toMutableList()
        var asked = 0
        return KSafeSecretStore(
            read = { _, default -> left.removeAt(0) ?: default },
            has = { asked++ < hasFor },
            write = { _, _ -> error("no write") },
        )
    }

    /**
     * A Keystore that is busy at the launch: KSafe gives the default for that too, and the user would be told to erase
     * everything.
     */
    @Test
    fun aFaultThatPassesIsNoDamage() = runTest {
        val key = "ab".repeat(DefaultDatabaseKeyStore.KEY_SIZE)
        assertEquals(key, answering(null, key).get("a"))
        assertEquals(1_000, testScheduler.currentTime)
        assertEquals(key, answering(null, null, key).get("a"))

        fun keys(vararg answers: String?) =
            DefaultDatabaseKeyStore(
                answering(*answers),
                clear = {},
                platform = NoPlatformKeys,
                random = { error("no new key") },
            )
        assertIs<DatabaseKeyState.Present>(keys(null, key).read())
        assertEquals(DatabaseKeyState.Damaged, keys(null, null, null).read())
        assertIs<KeyVaultResult.Present<*>>(DefaultKeyVault(answering(null, "01".repeat(64))).identity())
    }

    @Test
    fun aStoredValueThatIsNoKeyIsDamageAtOnce() = runTest {
        val keys =
            DefaultDatabaseKeyStore(
                answering("no key"),
                clear = {},
                platform = NoPlatformKeys,
                random = { error("no new key") },
            )
        assertEquals(DatabaseKeyState.Damaged, keys.read())
        assertEquals(0, testScheduler.currentTime)
    }

    /**
     * At a start KSafe removes an entry without its key, maybe between two tries. No entry would mean: make new keys.
     */
    @Test
    fun anEntryThatGoesWhileItIsReadAgainIsDamagedAndNotAbsent() = runTest {
        assertFailsWith<SecretDamagedException> { answering(null, null, null, hasFor = 1).get("a") }
    }

    /** A lock shows at a later try: then it was no damage either. */
    @Test
    fun aLockAtALaterTryIsALock() = runTest {
        var reads = 0
        val store =
            KSafeSecretStore(
                read = { _, default -> if (reads++ == 0) default else throw IllegalStateException(locked.first()) },
                has = { true },
                write = { _, _ -> },
            )
        assertFailsWith<SecretsLockedException> { store.get("a") }
    }

    @Test
    fun noEntryAndAnEmptyOneAreNull() = runTest {
        assertNull(KSafeSecretStore(read = { _, default -> default }, has = { false }, write = { _, _ -> }).get("a"))
        assertNull(KSafeSecretStore(read = { _, _ -> "" }, has = { true }, write = { _, _ -> }).get("a"))
        assertEquals("b", KSafeSecretStore(read = { _, _ -> "b" }, has = { true }, write = { _, _ -> }).get("a"))
    }

    @Test
    fun theLogHasTheCodeAndNoNameOfAnEntry() {
        val code = IllegalStateException(faults.first(), IllegalArgumentException("secret")).keyStoreCode()

        assertTrue("-34018" in code && "IllegalStateException" in code && "IllegalArgumentException" in code, code)
        assertFalse("account" in code || "com.app" in code || "secret" in code, code)
        assertTrue("-34018" in IllegalStateException(faults[1]).keyStoreCode())
    }
}
