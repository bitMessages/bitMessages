package com.yet1other.bit.vault

sealed interface KeyVaultResult<out T> {
    data class Present<T>(val value: T) : KeyVaultResult<T>

    /** The store was read and has no such entry. */
    data object Absent : KeyVaultResult<Nothing>

    /** The device was not unlocked since boot: retry later, never recreate (architecture §3.8). */
    data object Unavailable : KeyVaultResult<Nothing>

    /** The entry is there and cannot be read, or the store does not work. Never recreate. */
    data class Failed(val cause: String) : KeyVaultResult<Nothing>
}
