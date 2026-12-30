package com.yet1other.bit.vault

import com.yet1other.bit.common.state.RandomBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import platform.CoreFoundation.CFBooleanGetTypeID
import platform.CoreFoundation.CFDictionaryGetCount
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFGetTypeID
import platform.CoreFoundation.CFStringGetTypeID
import platform.CoreFoundation.CFStringRef
import platform.Security.errSecParam
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecMatchLimit
import platform.Security.kSecReturnAttributes

/**
 * The real KSafe over a Keychain that refuses: Gradle starts a test program on its own, without the simulator's
 * services, and there the Keychain answers errSecNotAvailable. The same comes on a phone while the system is not ready.
 * That a key is kept and erased is seen in the app only.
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

    @Test
    fun aKeychainThatRefusesGivesNoIdentityAndNoEraseOfIt() = runTest {
        for (store in listOf(nativeSecretStore(), nativeSavedKeepStore())) {
            assertEquals(KeyVaultResult.Unavailable, DefaultKeyVault(store).createIdentity())
            assertEquals(null, store.get(DefaultKeyVault.IDENTITY_KEY))
            assertTrue(assertFailsWith<KeyNotErased> { store.erase() }.platformKeyLeft)
        }
    }

    /**
     * The Keychain may refuse here, but it must understand what it is asked. In a test of Gradle it refuses before it
     * reads the query: see the next test.
     */
    @Test
    fun theKeychainTakesOurQueries() {
        val list = listKeychain {}
        val delete = deleteFromKeychain(NO_KEY)
        println("Keychain: list $list, delete $delete")
        assertNotEquals(errSecParam, list)
        assertNotEquals(errSecParam, delete)
    }

    /**
     * A Boolean of a Kotlin map is an NSNumber, and the Keychain answers a flag of that kind with errSecParam: then no
     * wipe gets past its key.
     */
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun aFlagInAQueryIsACFBooleanAndTheRestAreStrings() {
        fun kind(query: CFDictionaryRef?, key: CFStringRef?): ULong =
            CFGetTypeID(assertNotNull(CFDictionaryGetValue(query, key)))
        withListQuery { query ->
            assertEquals(CFBooleanGetTypeID(), kind(query, kSecReturnAttributes))
            for (key in listOf(kSecClass, kSecAttrService, kSecMatchLimit)) assertEquals(
                CFStringGetTypeID(),
                kind(query, key),
            )
            assertEquals(4, CFDictionaryGetCount(query))
        }
        withDeleteQuery(NO_KEY) { query ->
            for (key in listOf(kSecClass, kSecAttrService, kSecAttrAccount)) assertEquals(
                CFStringGetTypeID(),
                kind(query, key),
            )
            assertEquals(3, CFDictionaryGetCount(query))
        }
    }

    private companion object {
        const val NO_KEY = "eu.anifantakis.ksafe.no-such-key"
    }
}
