package com.yet1other.bit.vault

import com.yet1other.bit.common.state.RandomBytes
import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRefVar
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
fun nativeDatabaseKeyStore(random: RandomBytes): DatabaseKeyStore = DefaultDatabaseKeyStore(
    KSafe(fileName = DefaultDatabaseKeyStore.FILE),
    KeychainKeys(DefaultDatabaseKeyStore.FILE),
    random,
)

private class KeychainKeys(private val file: String) : PlatformKeys {
    /** Null: a simulator where KSafe keeps its keys in a file, which nobody deletes behind its back. */
    override fun exists(): Boolean = keychainAccounts(platformKeyPrefix(file))?.contains(platformKeyName(file)) ?: true

    override fun destroy() = destroyKeychainKeys(platformKeyPrefix(file))
}

/** KSafe's keys are generic passwords of its own service; the name of the key is the account. */
@OptIn(ExperimentalForeignApi::class)
internal fun destroyKeychainKeys(prefix: String) {
    for (account in keychainAccounts(prefix).orEmpty()) {
        val status = withQuery(mapOf(name(kSecAttrAccount) to account)) { SecItemDelete(it) }
        check(status == errSecSuccess || status == errSecItemNotFound) { "Keychain error $status" }
    }
    check(keychainAccounts(prefix).isNullOrEmpty()) { "a key is left in the Keychain" }
}

/** Null where there is no Keychain. Throws when it does not answer: then nobody knows whether a key is left. */
@OptIn(ExperimentalForeignApi::class)
internal fun keychainAccounts(prefix: String): List<String>? = autoreleasepool {
    memScoped {
        val found = alloc<CFTypeRefVar>()
        val status = withQuery(mapOf(name(kSecReturnAttributes) to true, name(kSecMatchLimit) to name(kSecMatchLimitAll))) {
            SecItemCopyMatching(it, found.ptr)
        }
        if (status == errSecItemNotFound) return@memScoped emptyList()
        // On a simulator an unsigned app may not use the Keychain; KSafe keeps its keys in a file there, and clears that itself.
        if (onSimulator && status == errSecMissingEntitlement) return@memScoped null
        check(status == errSecSuccess) { "Keychain error $status" }
        (CFBridgingRelease(found.value) as List<*>)
            .mapNotNull { (it as Map<*, *>)[name(kSecAttrAccount)] as? String }
            .filter { it.startsWith(prefix) }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun withQuery(more: Map<Any?, Any?>, call: (CFDictionaryRef?) -> Int): Int {
    val query = CFBridgingRetain(
        mapOf<Any?, Any?>(name(kSecClass) to name(kSecClassGenericPassword), name(kSecAttrService) to KSAFE_SERVICE) + more,
    )
    return try {
        @Suppress("UNCHECKED_CAST")
        call(query as CFDictionaryRef?)
    } finally {
        CFRelease(query)
    }
}

/** The Security constants as Foundation strings; retained, as the bridge gives one count back. */
@OptIn(ExperimentalForeignApi::class)
private fun name(constant: CFStringRef?): Any? = CFBridgingRelease(CFRetain(constant))

private const val KSAFE_SERVICE = "eu.anifantakis.ksafe"
private val onSimulator = NSProcessInfo.processInfo.environment["SIMULATOR_UDID"] != null
