package com.yet1other.bit.vault

import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.KeyPair

/** Secrets of this phone (architecture §2.3, ADR-005): the identity keys of ADR-018 and ADR-029. */
interface KeyVault {
    suspend fun identity(): KeyVaultResult<IdentityKeys>

    /** Only after [identity] returned [KeyVaultResult.Absent] and the database has no identity row (ADR-005). */
    suspend fun createIdentity(): KeyVaultResult<IdentityKeys>
}

/**
 * The identity: an X25519 static key pair (Noise) and an Ed25519 signing key pair. The fingerprint and the
 * `PeerId` derive from the two public keys (ADR-018). Never printed.
 */
class IdentityKeys(val noiseStatic: KeyPair, val signing: KeyPair) {
    val fingerprint: ByteArray = Fingerprint.of(noiseStatic.publicKey, signing.publicKey)

    /** First 8 bytes of the fingerprint. */
    val peerId: ByteArray get() = fingerprint.copyOf(PEER_ID_SIZE)

    override fun toString(): String = "IdentityKeys(***)"

    companion object {
        const val PEER_ID_SIZE = Fingerprint.PEER_ID_SIZE
    }
}

sealed interface KeyVaultResult<out T> {
    data class Present<T>(val value: T) : KeyVaultResult<T>

    /** The store was read and has no such entry. */
    data object Absent : KeyVaultResult<Nothing>

    /** The device was not unlocked since boot: retry later, never recreate (architecture §3.8). */
    data object Unavailable : KeyVaultResult<Nothing>

    /** The entry is there and cannot be read, or the store does not work. Never recreate. */
    data class Failed(val cause: String) : KeyVaultResult<Nothing>
}

/**
 * The one KSafe store the vault uses (`fileName = "secrets"`). Values are strings. [get] is null only when there is no such
 * entry or it is empty. An entry that cannot be read throws: [SecretsLockedException] when an unlock or a later try may
 * help, [SecretDamagedException] when none will, anything else when it is a fault of the store.
 */
interface SecretStore {
    suspend fun get(key: String): String?
    suspend fun put(key: String, value: String)

    /** Done when the store has it. No such entry: nothing to do. */
    suspend fun delete(key: String) = put(key, "")
}

/** The key store does not answer before the device is unlocked, or for now. */
class SecretsLockedException(cause: Throwable? = null) : Exception("the key store is locked", cause)

/** The entry is there and stayed closed at several reads, without a word of a lock: it is damaged, or its platform key is gone. */
class SecretDamagedException : IllegalStateException("the entry cannot be opened")
