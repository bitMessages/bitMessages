package com.yet1other.bit.vault

/**
 * [platformKeyLeft]: what encrypts the store is still in the Keystore or the Keychain, so what it protects can still be
 * read.
 */
class KeyNotErased(val platformKeyLeft: Boolean, cause: Throwable) :
    Exception(if (platformKeyLeft) "the platform key of a store is left" else "a store is not emptied", cause)
