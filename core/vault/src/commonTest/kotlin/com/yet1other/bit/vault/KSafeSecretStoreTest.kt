package com.yet1other.bit.vault

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The messages are those of KSafe 3.3.2: a new version must be compared with them. */
class KSafeSecretStoreTest {

    private val locked = listOf(
        "KSafe: Cannot access Keystore key - device is locked.",
        "KSafe: Cannot access Keychain - device is locked. Try again.",
        "KSafe: Keychain error -25291 for account com.app.secrets.key",
        "KSafe: Failed to unwrap AES key with Secure Enclave: x [osstatus=-25308] [transient Keychain failure]",
    )
    private val faults = listOf(
        "KSafe: Keychain error -34018 for account com.app.secrets.key",
        "KSafe: Failed to store key in Keychain, status: -34018",
        "KSafe: AES-GCM authentication failed",
        "disk I/O error",
    )

    private fun failing(message: String) = IllegalStateException(message).let { error ->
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
        assertIs<KeyVaultResult.Failed>(DefaultKeyVault(store).createIdentity())
        assertEquals(0, writes)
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
