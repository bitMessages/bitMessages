package com.yet1other.bit.vault

import com.yet1other.bit.common.state.RandomBytes
import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSProcessInfo
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecMissingEntitlement
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitAll
import platform.Security.kSecReturnAttributes

/** One per process, as [nativeSecretStore]. */
fun nativeDatabaseKeyStore(random: RandomBytes): DatabaseKeyStore =
    DefaultDatabaseKeyStore(
        KSafe(fileName = DefaultDatabaseKeyStore.FILE),
        KeychainKeys(DefaultDatabaseKeyStore.FILE),
        random,
    )

internal class KeychainKeys(private val file: String) : PlatformKeys {
    /** Null: a simulator where KSafe keeps its keys in a file, which nobody deletes behind its back. */
    override fun exists(): Boolean = keychainAccounts(platformKeyPrefix(file))?.contains(platformKeyName(file)) ?: true

    override fun destroy(): Boolean = destroyKeychainKeys(platformKeyPrefix(file))
}

/** KSafe's keys are generic passwords of its own service; the name of the key is the account. */
internal fun destroyKeychainKeys(prefix: String): Boolean {
    val found = keychainAccounts(prefix).orEmpty()
    for (account in found) {
        val status = deleteFromKeychain(account)
        check(status == errSecSuccess || status == errSecItemNotFound) { "Keychain error $status" }
    }
    check(keychainAccounts(prefix).isNullOrEmpty()) { "a key is left in the Keychain" }
    return found.isNotEmpty()
}

/** Null where there is no Keychain. Throws when it does not answer: then nobody knows whether a key is left. */
internal fun keychainAccounts(prefix: String): List<String>? {
    var accounts = emptyList<String>()
    val status = listKeychain { accounts = it }
    // On a simulator an unsigned app may not use the Keychain; KSafe keeps its keys in a file there, and clears that
    // itself.
    if (onSimulator && status == errSecMissingEntitlement) return null
    check(status == errSecSuccess || status == errSecItemNotFound) { "Keychain error $status" }
    return accounts.filter { it.startsWith(prefix) }
}

/** The status of the Keychain. [found] gets the accounts of KSafe's service when there are any. */
@OptIn(ExperimentalForeignApi::class)
internal fun listKeychain(found: (List<String>) -> Unit): Int = autoreleasepool {
    memScoped {
        val result = alloc<CFTypeRefVar>()
        val status = withListQuery { SecItemCopyMatching(it, result.ptr) }
        if (status == errSecSuccess) {
            val account = CFBridgingRelease(CFRetain(kSecAttrAccount))
            found((CFBridgingRelease(result.value) as List<*>).mapNotNull { (it as Map<*, *>)[account] as? String })
        }
        status
    }
}

/** The status of the Keychain. */
@OptIn(ExperimentalForeignApi::class)
internal fun deleteFromKeychain(account: String): Int = withDeleteQuery(account) { SecItemDelete(it) }

@OptIn(ExperimentalForeignApi::class)
internal fun <T> withListQuery(call: (CFDictionaryRef?) -> T): T =
    withQuery(
        {
            CFDictionarySetValue(it, kSecReturnAttributes, kCFBooleanTrue)
            CFDictionarySetValue(it, kSecMatchLimit, kSecMatchLimitAll)
        },
        call,
    )

@OptIn(ExperimentalForeignApi::class)
internal fun <T> withDeleteQuery(account: String, call: (CFDictionaryRef?) -> T): T {
    val name = CFBridgingRetain(account)
    return try {
        withQuery({ CFDictionarySetValue(it, kSecAttrAccount, name) }, call)
    } finally {
        CFRelease(name)
    }
}

/**
 * A Core Foundation dictionary filled by hand, not a Kotlin map: a Boolean of a map crosses as an NSNumber, and the
 * Keychain answers a flag that is no CFBoolean with errSecParam. The dictionary retains what is put in.
 */
@OptIn(ExperimentalForeignApi::class)
private fun <T> withQuery(more: (CFMutableDictionaryRef?) -> Unit, call: (CFDictionaryRef?) -> T): T {
    val service = CFBridgingRetain(KSAFE_SERVICE)
    val query =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    return try {
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, service)
        more(query)
        call(query)
    } finally {
        CFRelease(query)
        CFRelease(service)
    }
}

private const val KSAFE_SERVICE = "eu.anifantakis.ksafe"
private val onSimulator = NSProcessInfo.processInfo.environment["SIMULATOR_UDID"] != null
