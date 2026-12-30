package com.yet1other.bit.vault

/**
 * The entry is there and stayed closed at several reads, without a word of a lock: it is damaged, or its platform key
 * is gone.
 */
class SecretDamagedException : IllegalStateException("the entry cannot be opened")
