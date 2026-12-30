package com.yet1other.bit.vault

/** The key store does not answer before the device is unlocked, or for now. */
class SecretsLockedException(cause: Throwable? = null) : Exception("the key store is locked", cause)
