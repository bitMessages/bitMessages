package com.yet1other.bit.vault

import com.yet1other.bit.common.state.RandomBytes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The real KSafe over a Keychain that refuses: Gradle starts a test program on its own, without the simulator's services, and there the Keychain answers
 * errSecNotAvailable. The same comes on a phone while the system is not ready. That a key is kept and erased is seen in the app only.
 */
class NativeDatabaseKeyStoreTest {

    private val keys = nativeDatabaseKeyStore(RandomBytes { size -> ByteArray(size) })

    @Test
    fun aKeychainThatRefusesGivesNoKeyAndNoDamage() = runTest {
        assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake())
        assertEquals(DatabaseKeyState.Unavailable, keys.readOrMake(), "also at the next try")
    }

    @Test
    fun anEraseThatCannotAskTheKeychainFails() = runTest {
        assertTrue(assertFailsWith<KeyNotErased> { keys.erase() }.platformKeyLeft)
    }
}
