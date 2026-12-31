package com.yet1other.bit.vault

/** The keys that KSafe made in the Keystore or the Keychain for one store. */
internal interface PlatformKeys {
    /** Whether the one is there that KSafe encrypts the entries of the store with. Throws when that cannot be told. */
    fun exists(): Boolean

    /** Deletes them and looks again; whether there was one. Throws when one is left, or when that cannot be told. */
    fun destroy(): Boolean
}
